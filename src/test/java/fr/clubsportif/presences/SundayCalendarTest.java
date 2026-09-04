package fr.clubsportif.presences;

import fr.clubsportif.presences.service.SundayCalendar;
import org.junit.jupiter.api.Test;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Le calendrier est la seule regle de date de l'application : il merite un test
 * qui tourne sans base ni contexte Spring.
 */
class SundayCalendarTest {

    private final SundayCalendar calendar = new SundayCalendar();

    @Test
    void seul_le_dimanche_est_un_jour_de_seance() {
        assertTrue(calendar.isSessionDay(LocalDate.of(2026, 9, 6)));   // dimanche
        assertFalse(calendar.isSessionDay(LocalDate.of(2026, 9, 7)));  // lundi
        assertFalse(calendar.isSessionDay(null));
    }

    @Test
    void le_dimanche_courant_est_le_jour_meme_si_on_est_dimanche() {
        LocalDate dimanche = LocalDate.of(2026, 9, 6);
        assertEquals(dimanche, calendar.currentSunday(dimanche));
        assertEquals(dimanche, calendar.currentSunday(LocalDate.of(2026, 9, 9)));
    }

    @Test
    void les_derniers_dimanches_sont_du_plus_recent_au_plus_ancien() {
        List<LocalDate> dates = calendar.lastSundays(LocalDate.of(2026, 9, 9), 3);

        assertEquals(3, dates.size());
        assertEquals(LocalDate.of(2026, 9, 6), dates.get(0));
        assertEquals(LocalDate.of(2026, 8, 30), dates.get(1));
        assertEquals(LocalDate.of(2026, 8, 23), dates.get(2));
        dates.forEach(date -> assertEquals(DayOfWeek.SUNDAY, date.getDayOfWeek()));
    }

    @Test
    void les_prochains_dimanches_partent_du_dimanche_a_venir() {
        List<LocalDate> dates = calendar.upcomingSundays(LocalDate.of(2026, 9, 9), 2);

        assertEquals(LocalDate.of(2026, 9, 13), dates.get(0));
        assertEquals(LocalDate.of(2026, 9, 20), dates.get(1));
    }
}
