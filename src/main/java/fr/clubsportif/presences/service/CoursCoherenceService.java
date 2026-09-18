package fr.clubsportif.presences.service;

import fr.clubsportif.presences.domain.Club;
import fr.clubsportif.presences.domain.CoursCoherence;
import fr.clubsportif.presences.domain.CoursTechnique;
import fr.clubsportif.presences.repository.CoursCoherenceRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * L'analyse de coherence du catalogue : quand la refaire, et comment la garder.
 *
 * <h2>De loin en loin, et jamais pendant une generation</h2>
 * L'analyse coute un appel reseau. Le faire a chaque cours genere, c'est une
 * quarantaine d'appels pour une saison et plusieurs minutes d'attente sur un
 * bouton. Elle porte d'ailleurs sur le <strong>catalogue</strong>, pas sur un
 * cours : le resultat serait le meme quarante fois.
 *
 * <p>Elle se refait donc quand le programme a change, ou quand le rendez-vous
 * inscrit en base est passe — trois a six semaines, tire au hasard. Et elle se
 * refait <strong>avant</strong> la generation, hors de sa transaction : un appel
 * reseau d'une minute a l'interieur d'une transaction immobilise une connexion
 * du pool, et cette lecon a deja coute un correctif dans ce module.</p>
 *
 * <h2>Elle ne bloque jamais</h2>
 * Pas de cle d'API, reseau coupe, reponse illisible : la generation continue
 * avec {@link CoursAffinites#aucune()}, c'est-a-dire exactement comme avant que
 * cette analyse n'existe. Un cours moins bien equilibre vaut mieux qu'un bouton
 * qui ne rend pas la main.
 */
@Service
public class CoursCoherenceService {

    private static final Logger log = LoggerFactory.getLogger(CoursCoherenceService.class);

    private final CoursCoherenceRepository coherences;
    private final CoursCatalogueService catalogue;
    private final CoursAssistantService assistant;
    private final CoursCoherenceStore store;

    public CoursCoherenceService(CoursCoherenceRepository coherences,
                                 CoursCatalogueService catalogue,
                                 CoursAssistantService assistant,
                                 CoursCoherenceStore store) {
        this.coherences = coherences;
        this.catalogue = catalogue;
        this.assistant = assistant;
        this.store = store;
    }

    /**
     * Les affinites en vigueur pour ce club, rafraichies si elles ont vieilli.
     *
     * <p>A appeler <strong>hors transaction</strong> : elle peut declencher un
     * appel reseau. C'est le controleur qui s'en charge, avant de lancer la
     * generation.</p>
     */
    public CoursAffinites pour(Club club) {
        List<CoursTechnique> techniques = catalogue.techniquesActives(club);
        Set<Long> connues = identifiants(techniques);
        if (techniques.size() < 4) {
            // En dessous, il n'y a rien a equilibrer : un cours prend tout ce
            // qu'il trouve. Interroger l'assistant serait un appel pour rien.
            return CoursAffinites.aucune();
        }

        String empreinte = empreinte(techniques);
        CoursCoherence enregistree = coherences.findByClub(club).orElse(null);
        if (enregistree != null && !enregistree.perimee(empreinte)) {
            return CoursAffinites.lire(enregistree.getAnalyse(), connues);
        }

        if (!assistant.isEnabled()) {
            // Sans cle, on garde ce qu'on a — meme perime, il vaut mieux que
            // rien — et on ne reecrit pas la table a chaque generation.
            return enregistree == null
                    ? CoursAffinites.aucune()
                    : CoursAffinites.lire(enregistree.getAnalyse(), connues);
        }

        String json = assistant.analyserLaCoherence(techniques);
        if (json == null) {
            return enregistree == null
                    ? CoursAffinites.aucune()
                    : CoursAffinites.lire(enregistree.getAnalyse(), connues);
        }
        // L'ecriture vit dans un AUTRE bean : une methode transactionnelle
        // appelee depuis sa propre classe ne l'est pas. Voir CoursCoherenceStore.
        try {
            store.enregistrer(club, empreinte, json);
            log.info("Coherence du catalogue analysee pour le club {}.", club.getName());
        } catch (RuntimeException e) {
            // Deux generations lancees en meme temps sur un club qui n'avait pas
            // encore d'analyse : la seconde se heurte a l'unicite. Sans
            // consequence — elles ecrivaient la meme analyse du meme catalogue —
            // et surtout pas de quoi faire echouer la generation qui suit, ni la
            // suppression d'element du catalogue qui l'a declenchee.
            //
            // Large a dessein : l'echec peut arriver sous plusieurs formes selon
            // l'endroit ou il est detecte (violation d'unicite au flush, ou
            // annulation constatee au commit de la transaction imbriquee). Ce
            // qui se passe ensuite est le meme dans tous les cas : on garde
            // l'analyse en main et on continue. Rien ici n'est indispensable.
            log.info("Analyse de coherence non ecrite pour le club {} ({}) : elle vient "
                    + "probablement de l'etre par un autre appel.", club.getName(),
                    e.getClass().getSimpleName());
        }
        return CoursAffinites.lire(json, connues);
    }

    /** La date de la derniere analyse, pour l'ecran du catalogue. */
    @Transactional(readOnly = true)
    public Instant derniereAnalyse(Club club) {
        return coherences.findByClub(club).map(CoursCoherence::getAnalyseeLe).orElse(null);
    }

    /**
     * Ce qui resume l'etat du catalogue.
     *
     * <p>Le nombre de defenses ne suffit pas : en retirer une et en ajouter une
     * autre laisserait l'empreinte inchangee. La somme des identifiants actifs
     * la fait bouger des qu'une ligne entre ou sort, et se calcule sans requete
     * supplementaire.</p>
     *
     * <h2>Pourquoi elle porte aussi sur le contenu des lignes</h2>
     * Les identifiants seuls ne disaient rien des <em>attaques</em>, des
     * familles ni des ceintures — or c'est exactement ce que l'analyse regarde.
     * Corriger les attaques de quinze defenses laissait donc l'empreinte
     * inchangee, et une analyse devenue fausse restait en vigueur jusqu'au
     * rendez-vous suivant, trois a six semaines plus tard. Tout est deja charge
     * en memoire : l'ajouter ne coute aucune requete.
     */
    static String empreinte(List<CoursTechnique> techniques) {
        long somme = 0;
        long produit = 1;
        for (CoursTechnique technique : techniques) {
            if (technique.getId() == null) {
                continue;
            }
            somme += technique.getId();
            produit = (produit * 31 + technique.getId()) % 1_000_000_007L;
            produit = (produit * 31 + signature(technique)) % 1_000_000_007L;
        }
        return techniques.size() + "-" + somme + "-" + produit;
    }

    /** Ce qui, dans une defense, change le jugement de l'assistant. */
    private static long signature(CoursTechnique technique) {
        long valeur = technique.getFamille() == null ? 0 : technique.getFamille().ordinal() + 1;
        valeur = valeur * 97 + (technique.getNiveau() == null ? 0 : technique.getNiveau().ordinal() + 1);
        // Les attaques triees : le meme ensemble doit rendre la meme valeur,
        // quel que soit l'ordre ou la base les a rendues.
        List<Long> attaques = new java.util.ArrayList<>();
        for (fr.clubsportif.presences.domain.CoursAttaque attaque : technique.attaquesActives()) {
            if (attaque.getId() != null) {
                attaques.add(attaque.getId());
            }
        }
        java.util.Collections.sort(attaques);
        for (Long id : attaques) {
            valeur = (valeur * 131 + id) % 1_000_000_007L;
        }
        return valeur;
    }

    private static Set<Long> identifiants(List<CoursTechnique> techniques) {
        Set<Long> ids = new LinkedHashSet<>();
        for (CoursTechnique technique : techniques) {
            if (technique.getId() != null) {
                ids.add(technique.getId());
            }
        }
        return ids;
    }
}
