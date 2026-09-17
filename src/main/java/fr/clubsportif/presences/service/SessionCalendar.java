package fr.clubsportif.presences.service;

import fr.clubsportif.presences.domain.TrainingGroup;
import org.springframework.stereotype.Component;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;

/**
 * Le calendrier des seances. Successeur de {@code SundayCalendar}, renomme
 * parce qu'il ne dit plus la meme chose.
 *
 * <h2>Le jour n'est plus une constante</h2>
 * Les cours avaient lieu le dimanche, et une seule methode suffisait a le dire.
 * Un groupe declare desormais ses jours — dimanche, mardi, samedi, ou une
 * combinaison. Toutes les questions de date passent donc par un groupe :
 * « quelle est la prochaine seance » n'a plus de reponse dans l'absolu.
 *
 * <p>Garder le nom {@code SundayCalendar} aurait ete le piege deja rencontre
 * avec {@code currentSunday} : un nom qui ment survit aux relectures, et la
 * confusion se paye des mois plus tard. Le renommage force le compilateur a
 * montrer chaque appelant.</p>
 *
 * <h2>Un groupe sans jour</h2>
 * L'ensemble peut etre vide — un groupe cree sans jours, ou une donnee abimee.
 * Chaque parcours est donc borne : sans cette precaution, chercher « la
 * prochaine seance » d'un groupe sans jour tournerait sans fin. Les methodes
 * renvoient alors {@code null} ou une liste vide, et l'ecran le dit.
 */
@Component
public class SessionCalendar {

    /**
     * Nombre de jours explores au plus avant d'abandonner. Deux ans : de quoi
     * traverser n'importe quelle interruption, et assez court pour qu'une
     * donnee abimee se solde par une reponse vide et non par un blocage.
     */
    private static final int HORIZON = 730;

    public boolean isSessionDay(TrainingGroup group, LocalDate date) {
        return group != null && date != null && group.trainsOn(date.getDayOfWeek());
    }

    /**
     * La seance vers laquelle le groupe se dirige : aujourd'hui si c'est un jour
     * de cours, sinon la prochaine. C'est la date sur laquelle la feuille
     * d'appel s'ouvre.
     *
     * <p>Le repere a change avec les jours multiples. Il etait « le dimanche de
     * la semaine en cours » ; parler de semaine n'a plus de sens quand un groupe
     * s'entraine le mardi et le samedi. « La prochaine seance, aujourd'hui
     * compris » se lit sans calendrier sous les yeux.</p>
     */
    public LocalDate currentOrNext(TrainingGroup group, LocalDate reference) {
        return chercher(group, reference, 1, true);
    }

    /** La prochaine seance strictement apres cette date. */
    public LocalDate next(TrainingGroup group, LocalDate date) {
        return chercher(group, date, 1, false);
    }

    /** La seance precedente, strictement avant cette date. */
    public LocalDate previous(TrainingGroup group, LocalDate date) {
        return chercher(group, date, -1, false);
    }

    /** La derniere seance revolue, aujourd'hui compris. Borne haute des comptes. */
    public LocalDate mostRecent(TrainingGroup group, LocalDate reference) {
        return chercher(group, reference, -1, true);
    }

    /**
     * Les {@code count} dernieres dates de seance, de la plus recente a la plus
     * ancienne. Sert au registre et aux historiques : ce sont des dates
     * theoriques, qu'une seance ait eu lieu ou non.
     */
    public List<LocalDate> lastSessions(TrainingGroup group, LocalDate reference, int count) {
        return parcourir(group, reference, count, -1);
    }

    /** Les {@code count} prochaines dates, celle du jour incluse. */
    public List<LocalDate> upcomingSessions(TrainingGroup group, LocalDate reference, int count) {
        return parcourir(group, reference, count, 1);
    }

    /**
     * Toutes les dates de cours d'un groupe entre deux bornes, incluses.
     *
     * <h2>Pourquoi une methode de plus</h2>
     * Les autres comptent des seances ; celle-ci couvre une periode. La
     * difference n'est pas cosmetique : « generer les cours jusqu'a la fin de la
     * saison » ne sait pas combien de seances cela represente, et le deviner par
     * un {@code count} majore puis filtrer donnerait un resultat tronque le jour
     * ou un groupe passe a trois jours par semaine.
     *
     * <p>La borne de securite reste {@link #HORIZON} jours parcourus : une
     * periode absurde rend une liste courte plutot que de tourner longtemps.</p>
     */
    public List<LocalDate> entre(TrainingGroup group, LocalDate debut, LocalDate fin) {
        List<LocalDate> dates = new ArrayList<>();
        if (group == null || debut == null || fin == null || fin.isBefore(debut)) {
            return dates;
        }
        LocalDate curseur = debut;
        for (int i = 0; i < HORIZON && !curseur.isAfter(fin); i++) {
            if (group.trainsOn(curseur.getDayOfWeek())) {
                dates.add(curseur);
            }
            curseur = curseur.plusDays(1);
        }
        return dates;
    }

    /**
     * Les seances a venir sur les jours ou <em>ce moniteur</em> encadre. Un
     * moniteur du mardi n'a rien a declarer pour un dimanche : lui proposer la
     * date reviendrait a lui demander une reponse qui n'existe pas.
     */
    public List<LocalDate> upcomingSessions(TrainingGroup group, Set<DayOfWeek> jours,
                                            LocalDate reference, int count) {
        List<LocalDate> dates = new ArrayList<>();
        if (group == null || jours == null || jours.isEmpty()) {
            return dates;
        }
        LocalDate curseur = reference;
        for (int i = 0; i < HORIZON && dates.size() < count; i++) {
            if (group.trainsOn(curseur.getDayOfWeek()) && jours.contains(curseur.getDayOfWeek())) {
                dates.add(curseur);
            }
            curseur = curseur.plusDays(1);
        }
        return dates;
    }

    // ------------------------------------------------------------ mecanique

    private LocalDate chercher(TrainingGroup group, LocalDate depart, int pas, boolean inclusif) {
        if (group == null || depart == null || group.getDays().isEmpty()) {
            return null;
        }
        LocalDate curseur = inclusif ? depart : depart.plusDays(pas);
        for (int i = 0; i < HORIZON; i++) {
            if (group.trainsOn(curseur.getDayOfWeek())) {
                return curseur;
            }
            curseur = curseur.plusDays(pas);
        }
        return null;
    }

    private List<LocalDate> parcourir(TrainingGroup group, LocalDate depart, int count, int pas) {
        List<LocalDate> dates = new ArrayList<>();
        if (group == null || depart == null || count <= 0 || group.getDays().isEmpty()) {
            return dates;
        }
        LocalDate curseur = depart;
        for (int i = 0; i < HORIZON && dates.size() < count; i++) {
            if (group.trainsOn(curseur.getDayOfWeek())) {
                dates.add(curseur);
            }
            curseur = curseur.plusDays(pas);
        }
        return Collections.unmodifiableList(dates);
    }
}
