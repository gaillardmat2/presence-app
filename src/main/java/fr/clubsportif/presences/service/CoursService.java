package fr.clubsportif.presences.service;

import fr.clubsportif.presences.domain.Club;
import fr.clubsportif.presences.domain.CoursSeance;
import fr.clubsportif.presences.domain.Monitor;
import fr.clubsportif.presences.domain.TrainingGroup;
import fr.clubsportif.presences.repository.CoursSeanceRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.util.List;

/**
 * Le va-et-vient entre un cours et les suivants.
 *
 * <h2>Le geste central du module</h2>
 * Un moniteur ecrit ce qui s'est passe, valide, et les cours a venir changent.
 * C'est tout l'interet d'un programme genere plutot qu'ecrit une fois pour
 * toutes : il se corrige avec l'experience du tapis au lieu de vieillir dans un
 * classeur.
 *
 * <h2>Rien dit, rien fait</h2>
 * Un commentaire vide ne declenche aucune regeneration. C'est une demande
 * explicite du club, et elle est juste : ouvrir la page d'un cours et la
 * refermer ne doit pas rebattre le trimestre. La regeneration est la
 * consequence d'une remarque, jamais d'une visite.
 */
@Service
public class CoursService {

    private final CoursSeanceRepository seances;
    private final CoursCatalogueService catalogue;
    private final CoursGenerationService generation;
    private final CoursAssistantService assistant;
    private final CoursCoherenceService coherence;

    public CoursService(CoursSeanceRepository seances,
                        CoursCatalogueService catalogue,
                        CoursGenerationService generation,
                        CoursAssistantService assistant,
                        CoursCoherenceService coherence) {
        this.seances = seances;
        this.catalogue = catalogue;
        this.generation = generation;
        this.assistant = assistant;
        this.coherence = coherence;
    }

    /** Ce qu'a produit l'enregistrement d'un retour, pour le dire a l'ecran. */
    public record Suite(String consigne, int seancesRefaites, boolean interpretee) {

        public String getConsigne() {
            return consigne;
        }

        public int getSeancesRefaites() {
            return seancesRefaites;
        }

        public boolean isInterpretee() {
            return interpretee;
        }
    }

    @Transactional(readOnly = true)
    public List<CoursSeance> calendrier(Club club, LocalDate debut, LocalDate fin) {
        return seances.duClubEntre(club.getId(), debut, fin);
    }

    /**
     * Une seance et son contenu, prets a etre affiches.
     *
     * <p>Les lignes sont ramenees par la requete elle-meme, et non initialisees
     * apres coup : cette methode est appelee depuis d'autres methodes de cette
     * classe, ou l'annotation transactionnelle ne s'applique pas — Spring passe
     * par un proxy, qu'un appel interne court-circuite. Avec un chargement
     * explicite, le probleme ne se pose pas.</p>
     */
    public CoursSeance seance(Long id, Club club) {
        List<CoursSeance> trouvees = seances.avecLignes(id);
        if (trouvees.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Cours introuvable");
        }
        CoursSeance seance = trouvees.get(0);
        TrainingGroup groupe = seance.getGroup();
        if (groupe == null || groupe.getClub() == null || club == null
                || !groupe.getClub().getId().equals(club.getId())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Ce cours appartient à un autre club");
        }
        return seance;
    }

    /** Le groupe d'une seance : le controleur en a besoin pour verifier les droits. */
    public Long groupeDe(Long seanceId, Club club) {
        return seance(seanceId, club).getGroup().getId();
    }

    /**
     * Enregistre un retour, en tire une consigne, et refait les cours suivants.
     *
     * <h2>Pourquoi ce n'est pas une seule transaction</h2>
     * Parce qu'au milieu il y a un appel reseau qui peut durer une minute.
     * Tenir une transaction ouverte et des lignes verrouillees pendant ce
     * temps-la immobilise une connexion du pool par moniteur qui valide : trois
     * validations un soir de cours, et l'application entiere attend. L'appel se
     * fait donc <strong>avant</strong>, hors transaction, et l'ecriture qui suit
     * est courte.
     *
     * @return {@code null} si le retour est vide : rien n'a ete ecrit, rien n'a bouge
     */
    public Suite enregistrerRetour(Long seanceId, Club club, String retour, Monitor auteur) {
        String propre = retour == null ? "" : retour.trim();
        if (propre.isEmpty()) {
            return null;
        }
        if (propre.length() > 4000) {
            propre = propre.substring(0, 4000);
        }

        CoursSeance seance = seanceModifiable(seanceId, club);
        // Hors transaction : voir l'en-tete de methode.
        CoursDirectives directives =
                assistant.interpreter(seance, catalogue.techniquesActives(club), propre);

        // L'ecriture vit dans un AUTRE bean, et ce n'est pas un detail : une
        // methode @Transactional appelee depuis la meme classe court-circuite le
        // proxy de Spring et ne s'execute pas en transaction du tout.
        // Les affinites se lisent AVANT d'entrer en transaction, pour la meme
        // raison que l'interpretation ci-dessus : leur rafraichissement peut
        // declencher un appel reseau.
        CoursAffinites affinites = coherence.pour(club);
        CoursGenerationService.Bilan bilan =
                generation.appliquerRetour(seanceId, propre, directives, auteur, affinites);
        return new Suite(directives.getResume(), bilan.seancesEcrites(), assistant.isEnabled());
    }

    /**
     * La seance sur laquelle ce retour peut porter.
     *
     * <p>Un retour se rapporte a un cours <em>qui a eu lieu</em>. Commenter un
     * cours de juin en septembre ne dirait rien de vrai, et aurait un effet
     * durable : un cours commente n'est plus jamais regenere, donc il serait
     * gele neuf mois durant sur un tirage tire d'un catalogue perime.</p>
     */
    public CoursSeance seanceModifiable(Long seanceId, Club club) {
        CoursSeance seance = seance(seanceId, club);
        if (seance.getDate() != null && seance.getDate().isAfter(LocalDate.now())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Ce cours n'a pas encore eu lieu : le retour s'écrit après la séance");
        }
        return seance;
    }

}
