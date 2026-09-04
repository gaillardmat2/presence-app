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

    /**
     * Le coeur du sujet : un mercredi, la semaine en cours regarde devant elle,
     * et le dernier dimanche revolu regarde derriere. Les deux sont a une
     * semaine d'ecart, et les confondre decalait la feuille d'appel d'un cours.
     */
    @Test
    void la_semaine_en_cours_va_jusqu_au_dimanche_a_venir() {
        LocalDate mercredi = LocalDate.of(2026, 9, 9);
        assertEquals(LocalDate.of(2026, 9, 13), calendar.sundayOfWeek(mercredi));
        assertEquals(LocalDate.of(2026, 9, 6), calendar.mostRecentSunday(mercredi));
    }

    @Test
    void un_dimanche_les_deux_reperes_tombent_sur_le_jour_meme() {
        LocalDate dimanche = LocalDate.of(2026, 9, 6);
        assertEquals(dimanche, calendar.sundayOfWeek(dimanche));
        assertEquals(dimanche, calendar.mostRecentSunday(dimanche));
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
