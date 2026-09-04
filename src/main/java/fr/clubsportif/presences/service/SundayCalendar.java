package fr.clubsportif.presences.service;

import org.springframework.stereotype.Component;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.List;

/**
 * En version 1 les cours n'ont lieu que le dimanche. Tout le calendrier de
 * l'application passe par ici : c'est le seul endroit a changer le jour ou le
 * club voudra plusieurs creneaux.
 *
 * <p>Deux dimanches differents cohabitent, et les confondre est l'erreur facile.
 * La semaine belge va du lundi au dimanche : le dimanche <em>de la semaine en
 * cours</em> est donc celui qui vient, tandis que le dernier dimanche
 * <em>passe</em> appartient deja a la semaine precedente. Un vendredi, les deux
 * sont a une semaine d'ecart. La feuille d'appel veut le premier, les
 * statistiques le second — d'ou deux methodes nommees sans ambiguite.</p>
 */
@Component
public class SundayCalendar {

    public boolean isSessionDay(LocalDate date) {
        return date != null && date.getDayOfWeek() == DayOfWeek.SUNDAY;
    }

    /**
     * Le dimanche de la semaine en cours : celui qui vient, ou aujourd'hui s'il
     * est deja dimanche. C'est la seance vers laquelle on se dirige, donc la
     * date sur laquelle la feuille d'appel s'ouvre.
     */
    public LocalDate sundayOfWeek(LocalDate reference) {
        return reference.with(TemporalAdjusters.nextOrSame(DayOfWeek.SUNDAY));
    }

    /**
     * Le dernier dimanche revolu, aujourd'hui compris s'il est dimanche. C'est
     * la derniere seance qui a pu avoir lieu : la borne haute de tout ce qui se
     * compte, statistiques et historiques.
     */
    public LocalDate mostRecentSunday(LocalDate reference) {
        return reference.with(TemporalAdjusters.previousOrSame(DayOfWeek.SUNDAY));
    }

    public LocalDate nextSunday(LocalDate reference) {
        return reference.with(TemporalAdjusters.next(DayOfWeek.SUNDAY));
    }

    public LocalDate previousSunday(LocalDate reference) {
        return reference.with(TemporalAdjusters.previous(DayOfWeek.SUNDAY));
    }

    /** Les {@code count} derniers dimanches revolus, du plus recent au plus ancien. */
    public List<LocalDate> lastSundays(LocalDate reference, int count) {
        List<LocalDate> dates = new ArrayList<>();
        LocalDate cursor = mostRecentSunday(reference);
        for (int i = 0; i < count; i++) {
            dates.add(cursor);
            cursor = cursor.minusWeeks(1);
        }
        return dates;
    }

    /** Les {@code count} prochains dimanches, celui de la semaine en cours inclus. */
    public List<LocalDate> upcomingSundays(LocalDate reference, int count) {
        List<LocalDate> dates = new ArrayList<>();
        LocalDate cursor = sundayOfWeek(reference);
        for (int i = 0; i < count; i++) {
            dates.add(cursor);
            cursor = cursor.plusWeeks(1);
        }
        return dates;
    }
}
