package fr.clubsportif.presences;

import fr.clubsportif.presences.domain.Club;
import fr.clubsportif.presences.domain.TrainingDays;
import fr.clubsportif.presences.domain.TrainingGroup;
import fr.clubsportif.presences.service.SessionCalendar;
import org.junit.jupiter.api.Test;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Le calendrier decide desormais du jour a partir du groupe. Ses reponses se
 * verifient sans base ni contexte Spring : un groupe, des jours, des dates.
 */
class SessionCalendarTest {

    private final SessionCalendar calendar = new SessionCalendar();

    private TrainingGroup groupe(DayOfWeek... jours) {
        TrainingGroup group = new TrainingGroup();
        group.setName("Test");
        group.setDays(Set.of(jours));
        return group;
    }

    @Test
    void la_prochaine_seance_inclut_aujourd_hui() {
        TrainingGroup dimanche = groupe(DayOfWeek.SUNDAY);
        LocalDate leDimanche = LocalDate.of(2026, 9, 6);

        assertEquals(leDimanche, calendar.currentOrNext(dimanche, leDimanche));
        assertEquals(leDimanche, calendar.currentOrNext(dimanche, LocalDate.of(2026, 9, 2)));
    }

    @Test
    void un_groupe_du_mardi_et_du_samedi_alterne() {
        TrainingGroup semaine = groupe(DayOfWeek.TUESDAY, DayOfWeek.SATURDAY);
        LocalDate mercredi = LocalDate.of(2026, 9, 9);

        assertEquals(LocalDate.of(2026, 9, 12), calendar.currentOrNext(semaine, mercredi));  // samedi
        assertEquals(LocalDate.of(2026, 9, 8), calendar.previous(semaine, mercredi));        // mardi
        assertEquals(LocalDate.of(2026, 9, 12), calendar.next(semaine, mercredi));
    }

    @Test
    void les_dernieres_seances_vont_de_la_plus_recente_a_la_plus_ancienne() {
        TrainingGroup semaine = groupe(DayOfWeek.TUESDAY, DayOfWeek.SATURDAY);
        List<LocalDate> dates = calendar.lastSessions(semaine, LocalDate.of(2026, 9, 12), 3);

        assertEquals(List.of(
                LocalDate.of(2026, 9, 12),   // samedi
                LocalDate.of(2026, 9, 8),    // mardi
                LocalDate.of(2026, 9, 5)),   // samedi precedent
                dates);
    }

    /**
     * Le piege du parcours jour par jour : sans borne, un groupe sans jour
     * ferait tourner la recherche sans fin. La reponse doit etre vide, pas un
     * blocage.
     */
    @Test
    void un_groupe_sans_jour_ne_bloque_pas() {
        TrainingGroup vide = new TrainingGroup();
        vide.setDays(Set.of());

        assertNull(calendar.currentOrNext(vide, LocalDate.of(2026, 9, 9)));
        assertNull(calendar.next(vide, LocalDate.of(2026, 9, 9)));
        assertTrue(calendar.lastSessions(vide, LocalDate.of(2026, 9, 9), 5).isEmpty());
    }

    @Test
    void les_seances_d_un_moniteur_se_limitent_a_ses_jours() {
        TrainingGroup trois = groupe(DayOfWeek.SUNDAY, DayOfWeek.TUESDAY, DayOfWeek.SATURDAY);
        List<LocalDate> dates = calendar.upcomingSessions(
                trois, Set.of(DayOfWeek.SATURDAY), LocalDate.of(2026, 9, 7), 2);

        assertEquals(List.of(LocalDate.of(2026, 9, 12), LocalDate.of(2026, 9, 19)), dates);
    }

    // ------------------------------------------------------------ la regle

    /**
     * La restriction appartient au club. Ce test decrit le cas reel : un club
     * qui tient cours dimanche, mardi, jeudi et samedi, coupe en deux groupes.
     */
    @Test
    void un_eleve_tient_dans_un_seul_groupe_de_jours_du_club() {
        Club club = new Club();
        club.setName("Ciney");
        club.setDays(Set.of(DayOfWeek.SUNDAY, DayOfWeek.TUESDAY, DayOfWeek.THURSDAY, DayOfWeek.SATURDAY));
        club.setTrackAName("Dimanche");
        club.setTrackADays(TrainingDays.format(Set.of(DayOfWeek.SUNDAY)));
        club.setTrackBName("Semaine");
        club.setTrackBDays(TrainingDays.format(
                Set.of(DayOfWeek.TUESDAY, DayOfWeek.THURSDAY, DayOfWeek.SATURDAY)));

        assertTrue(club.acceptsForStudent(Set.of(DayOfWeek.SUNDAY)));
        assertTrue(club.acceptsForStudent(Set.of(DayOfWeek.THURSDAY)));
        assertTrue(club.acceptsForStudent(Set.of(DayOfWeek.TUESDAY, DayOfWeek.SATURDAY)));

        // Les deux cotes a la fois : refuse.
        assertFalse(club.acceptsForStudent(Set.of(DayOfWeek.SUNDAY, DayOfWeek.THURSDAY)));
        // Un jour que le club ne tient pas : refuse aussi.
        assertFalse(club.acceptsForStudent(Set.of(DayOfWeek.MONDAY)));
        assertFalse(club.acceptsForStudent(Set.of()));
    }

    /** Sans groupes definis, le club n'impose que ses propres jours. */
    @Test
    void un_club_sans_groupes_n_impose_aucune_repartition() {
        Club libre = new Club();
        libre.setDays(Set.of(DayOfWeek.MONDAY, DayOfWeek.THURSDAY));

        assertFalse(libre.hasTracks());
        assertTrue(libre.acceptsForStudent(Set.of(DayOfWeek.MONDAY, DayOfWeek.THURSDAY)));
        assertFalse(libre.acceptsForStudent(Set.of(DayOfWeek.SUNDAY)));
    }

    /**
     * La regle ne vaut que pour les eleves. Un moniteur encadre les trois jours
     * s'il le faut : il suit les cours, il ne les prend pas. Ce test est la pour
     * qu'une generalisation bien intentionnee de la regle ne passe pas
     * inapercue.
     */
    @Test
    void un_groupe_peut_couvrir_les_trois_jours() {
        TrainingGroup trois = groupe(DayOfWeek.SUNDAY, DayOfWeek.TUESDAY, DayOfWeek.SATURDAY);

        assertTrue(trois.trainsOn(DayOfWeek.SUNDAY));
        assertTrue(trois.trainsOn(DayOfWeek.TUESDAY));
        assertTrue(trois.trainsOn(DayOfWeek.SATURDAY));
        assertEquals("TUESDAY,SATURDAY,SUNDAY", TrainingDays.format(trois.getDays()));
    }

    @Test
    void la_chaine_stockee_se_relit_dans_l_ordre_du_club() {
        assertEquals("SATURDAY,SUNDAY",
                TrainingDays.format(Set.of(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY)));
        assertEquals(Set.of(DayOfWeek.TUESDAY, DayOfWeek.SATURDAY),
                TrainingDays.parse("SATURDAY , tuesday"));
        assertEquals(Set.of(DayOfWeek.MONDAY), TrainingDays.parse("MONDAY"));
        assertEquals("mardi et samedi",
                TrainingDays.label(Set.of(DayOfWeek.SATURDAY, DayOfWeek.TUESDAY)));
    }
}
