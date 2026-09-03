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
 */
@Component
public class SundayCalendar {

    public boolean isSessionDay(LocalDate date) {
        return date != null && date.getDayOfWeek() == DayOfWeek.SUNDAY;
    }

    /** Le dimanche de la semaine en cours (aujourd'hui s'il est dimanche). */
    public LocalDate currentSunday(LocalDate reference) {
        if (reference.getDayOfWeek() == DayOfWeek.SUNDAY) {
            return reference;
        }
        return reference.with(TemporalAdjusters.previous(DayOfWeek.SUNDAY));
    }

    public LocalDate nextSunday(LocalDate reference) {
        return reference.with(TemporalAdjusters.next(DayOfWeek.SUNDAY));
    }

    public LocalDate previousSunday(LocalDate reference) {
        return reference.with(TemporalAdjusters.previous(DayOfWeek.SUNDAY));
    }

    /** Les {@code count} derniers dimanches, du plus recent au plus ancien. */
    public List<LocalDate> lastSundays(LocalDate reference, int count) {
        List<LocalDate> dates = new ArrayList<>();
        LocalDate cursor = currentSunday(reference);
        for (int i = 0; i < count; i++) {
            dates.add(cursor);
            cursor = cursor.minusWeeks(1);
        }
        return dates;
    }

    /** Les {@code count} prochains dimanches, celui de la semaine en cours inclus. */
    public List<LocalDate> upcomingSundays(LocalDate reference, int count) {
        List<LocalDate> dates = new ArrayList<>();
        LocalDate cursor = reference.getDayOfWeek() == DayOfWeek.SUNDAY
                ? reference
                : reference.with(TemporalAdjusters.next(DayOfWeek.SUNDAY));
        for (int i = 0; i < count; i++) {
            dates.add(cursor);
            cursor = cursor.plusWeeks(1);
        }
        return dates;
    }
}
