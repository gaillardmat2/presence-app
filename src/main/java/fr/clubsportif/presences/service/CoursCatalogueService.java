package fr.clubsportif.presences.service;

import fr.clubsportif.presences.domain.Belt;
import fr.clubsportif.presences.domain.BeltCategory;
import fr.clubsportif.presences.domain.Club;
import fr.clubsportif.presences.domain.CoursAttaque;
import fr.clubsportif.presences.domain.CoursCleFinale;
import fr.clubsportif.presences.domain.CoursTechnique;
import fr.clubsportif.presences.domain.FamilleDefense;
import fr.clubsportif.presences.repository.CoursAttaqueRepository;
import fr.clubsportif.presences.repository.CoursCleFinaleRepository;
import fr.clubsportif.presences.repository.CoursTechniqueRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Le catalogue technique d'un club : ses attaques, ses cles finales, ses
 * defenses.
 *
 * <h2>Ce que ce service refuse, et pourquoi</h2>
 * Il refuse de supprimer une attaque encore utilisee par une defense, et une
 * cle finale encore proposee par une defense. Ce n'est pas de la prudence de
 * principe : les cours deja donnes pointent sur ces lignes, et les effacer
 * reecrirait le passe — un cours de novembre montrerait soudain une case vide
 * la ou une technique avait ete travaillee. Ce qui sort du programme se
 * <strong>desactive</strong> : il disparait des listes de saisie et de la
 * generation, et reste lisible partout ou il a servi.
 */
@Service
public class CoursCatalogueService {

    private final CoursAttaqueRepository attaques;
    private final CoursCleFinaleRepository cles;
    private final CoursTechniqueRepository techniques;

    public CoursCatalogueService(CoursAttaqueRepository attaques,
                                 CoursCleFinaleRepository cles,
                                 CoursTechniqueRepository techniques) {
        this.attaques = attaques;
        this.cles = cles;
        this.techniques = techniques;
    }

    // ------------------------------------------------------------- lectures

    @Transactional(readOnly = true)
    public List<CoursAttaque> attaques(Club club) {
        return attaques.findByClubOrderByNomAsc(club);
    }

    @Transactional(readOnly = true)
    public List<CoursAttaque> attaquesActives(Club club) {
        return attaques.findByClubAndActifTrueOrderByNomAsc(club);
    }

    @Transactional(readOnly = true)
    public List<CoursCleFinale> cles(Club club) {
        return cles.findByClubOrderByNomAsc(club);
    }

    @Transactional(readOnly = true)
    public List<CoursCleFinale> clesActives(Club club) {
        return cles.findByClubAndActifTrueOrderByNomAsc(club);
    }

    /**
     * Le catalogue, dans l'ordre de la progression.
     *
     * <p>Le tri se fait ici et non en SQL : la ceinture est stockee sous son
     * nom, et un {@code order by} dessus donne l'ordre alphabetique — blanche,
     * bleue, jaune, marron, noire, orange, verte. Une colonne « Ceinture » qui
     * ment sur l'ordre de la progression est pire que pas de tri du tout.</p>
     */
    @Transactional(readOnly = true)
    public List<CoursTechnique> techniques(Club club) {
        List<CoursTechnique> tout = new ArrayList<>(techniques.duClub(club));
        tout.sort(java.util.Comparator
                .comparingInt((CoursTechnique t) -> t.getNiveau() == null ? 99 : t.getNiveau().getRank())
                .thenComparing(CoursTechnique::getNom, String.CASE_INSENSITIVE_ORDER));
        return tout;
    }

    /** Assez de matiere pour generer ? Une seule technique suffit, le club l'a dit. */
    @Transactional(readOnly = true)
    public boolean pretAGenerer(Club club) {
        return techniques.countByClub(club) > 0;
    }

    // -------------------------------------------------------------- ecriture

    @Transactional
    public CoursAttaque ajouterAttaque(Club club, String nom) {
        String propre = exigeNom(nom, "Le nom de l'attaque est obligatoire", 120);
        for (CoursAttaque existante : attaques.findByClubOrderByNomAsc(club)) {
            if (existante.getNom().equalsIgnoreCase(propre)) {
                // Reactiver plutot que refuser : « elle existe deja » sur une
                // attaque invisible parce que desactivee est une impasse.
                existante.setActif(true);
                return attaques.save(existante);
            }
        }
        CoursAttaque attaque = new CoursAttaque();
        attaque.setClub(club);
        attaque.setNom(propre);
        return attaques.save(attaque);
    }

    @Transactional
    public CoursCleFinale ajouterCle(Club club, String nom) {
        String propre = exigeNom(nom, "Le nom de la clé finale est obligatoire", 120);
        for (CoursCleFinale existante : cles.findByClubOrderByNomAsc(club)) {
            if (existante.getNom().equalsIgnoreCase(propre)) {
                existante.setActif(true);
                return cles.save(existante);
            }
        }
        CoursCleFinale cle = new CoursCleFinale();
        cle.setClub(club);
        cle.setNom(propre);
        return cles.save(cle);
    }

    /**
     * Une defense, et ce a quoi elle repond.
     *
     * @param clesChoisies les cles finales admises ; peut etre vide
     */
    @Transactional
    public CoursTechnique ajouterTechnique(Club club, Long attaqueId, String nom,
                                           FamilleDefense famille, Belt niveau,
                                           List<Long> clesChoisies) {
        CoursAttaque attaque = attaqueDuClub(club, attaqueId);
        String propre = exigeNom(nom, "Le nom de la défense est obligatoire", 160);
        if (niveau == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "La ceinture est obligatoire : sans elle, la technique n'entre dans aucun cours");
        }
        // Le module Cours travaille sur le cursus adulte. Une ceinture enfant
        // serait acceptee par la base et ne sortirait dans AUCUN cours : les
        // rangs ne se comparent pas entre cursus, donc la technique existerait
        // au catalogue sans jamais etre enseignee, et rien ne le dirait.
        if (niveau.getCategory() != BeltCategory.ADULTE) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Le programme technique suit le cursus adulte : choisissez une de ses ceintures");
        }

        CoursTechnique technique = new CoursTechnique();
        technique.setClub(club);
        technique.setAttaque(attaque);
        technique.setNom(propre);
        technique.setFamille(famille == null ? FamilleDefense.AUTRE : famille);
        technique.setNiveau(niveau);
        technique.setClesFinales(clesDuClub(club, clesChoisies));
        return techniques.save(technique);
    }

    @Transactional
    public void basculerTechnique(Club club, Long id) {
        CoursTechnique technique = techniques.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Technique introuvable"));
        exigeMemeClub(club, technique.getClub());
        technique.setActif(!technique.isActif());
        techniques.save(technique);
    }

    @Transactional
    public void basculerAttaque(Club club, Long id) {
        CoursAttaque attaque = attaqueDuClub(club, id);
        attaque.setActif(!attaque.isActif());
        attaques.save(attaque);
    }

    @Transactional
    public void basculerCle(Club club, Long id) {
        CoursCleFinale cle = cles.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Clé finale introuvable"));
        exigeMemeClub(club, cle.getClub());
        cle.setActif(!cle.isActif());
        cles.save(cle);
    }

    // --------------------------------------------------------------- outils

    private CoursAttaque attaqueDuClub(Club club, Long id) {
        if (id == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Choisissez une attaque");
        }
        CoursAttaque attaque = attaques.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Attaque introuvable"));
        exigeMemeClub(club, attaque.getClub());
        return attaque;
    }

    private Set<CoursCleFinale> clesDuClub(Club club, List<Long> ids) {
        Set<CoursCleFinale> retenues = new LinkedHashSet<>();
        if (ids == null) {
            return retenues;
        }
        List<CoursCleFinale> duClub = cles.findByClubOrderByNomAsc(club);
        for (Long id : ids) {
            if (id == null) {
                continue;
            }
            for (CoursCleFinale cle : duClub) {
                if (cle.getId().equals(id)) {
                    retenues.add(cle);
                }
            }
        }
        return retenues;
    }

    /**
     * Le club porte est verifie a chaque ecriture, en plus du garde a l'entree
     * du controleur. Ce n'est pas redondant : l'identifiant vient d'un
     * formulaire, et rien n'empeche de poster celui d'un autre club.
     */
    private void exigeMemeClub(Club club, Club porte) {
        if (club == null || porte == null || !club.getId().equals(porte.getId())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Cet élément appartient à un autre club");
        }
    }

    private String exigeNom(String nom, String message, int max) {
        String propre = nom == null ? "" : nom.trim();
        if (propre.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
        }
        if (propre.length() > max) {
            propre = propre.substring(0, max);
        }
        return propre;
    }

    /** Les techniques d'un club, filtrees sur ce qui est encore au programme. */
    @Transactional(readOnly = true)
    public List<CoursTechnique> techniquesActives(Club club) {
        List<CoursTechnique> actives = new ArrayList<>();
        for (CoursTechnique technique : techniques.duClub(club)) {
            if (technique.isActif() && technique.getAttaque() != null && technique.getAttaque().isActif()) {
                actives.add(technique);
            }
        }
        return actives;
    }
}
