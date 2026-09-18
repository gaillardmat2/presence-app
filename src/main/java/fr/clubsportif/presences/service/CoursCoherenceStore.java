package fr.clubsportif.presences.service;

import fr.clubsportif.presences.domain.Club;
import fr.clubsportif.presences.domain.CoursCoherence;
import fr.clubsportif.presences.repository.CoursCoherenceRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.util.Random;

/**
 * L'ecriture de l'analyse de coherence, et rien d'autre.
 *
 * <h2>Pourquoi une classe pour trois lignes</h2>
 * Parce que l'ecriture doit etre transactionnelle et qu'elle est appelee depuis
 * {@link CoursCoherenceService}. Une methode {@code @Transactional} appelee
 * depuis sa propre classe court-circuite le proxy de Spring : l'annotation ne
 * fait rien, et rien ne le signale. Le « lire, puis ecrire » se retrouvait alors
 * en deux transactions distinctes — et deux gerants qui lancent une generation
 * a quelques secondes d'intervalle inseraient chacun leur ligne sur un club qui
 * n'en avait pas, jusqu'a la violation d'unicite.
 *
 * <h2>Une transaction a elle seule, et l'echec rattrape dehors</h2>
 * {@code REQUIRES_NEW} : si deux appels concurrents ecrivent la meme analyse,
 * le second viole l'unicite et sa transaction seule est annulee. Attraper le
 * conflit <em>ici</em> n'aurait servi a rien — la transaction est deja marquee
 * « a annuler », et le commit du proxy aurait leve une
 * {@code UnexpectedRollbackException} par-dessus, que personne n'attend. C'est
 * donc l'appelant qui l'attrape, et qui poursuit : les deux appels ecrivaient
 * la meme chose.
 */
@Service
public class CoursCoherenceStore {

    /** Le rendez-vous suivant : entre ces deux bornes, tire au hasard. */
    private static final int JOURS_MIN = 21;
    private static final int JOURS_MAX = 42;

    private final CoursCoherenceRepository coherences;
    private final Random hasard = new Random();

    public CoursCoherenceStore(CoursCoherenceRepository coherences) {
        this.coherences = coherences;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void enregistrer(Club club, String empreinte, String json) {
        CoursCoherence coherence = coherences.findByClub(club).orElseGet(CoursCoherence::new);
        coherence.setClub(club);
        coherence.setEmpreinte(empreinte);
        coherence.setAnalyse(json);
        coherence.setAnalyseeLe(Instant.now());
        coherence.setARefaireLe(Instant.now().plus(Duration.ofDays(
                JOURS_MIN + hasard.nextInt(JOURS_MAX - JOURS_MIN + 1))));
        coherences.save(coherence);
    }
}
