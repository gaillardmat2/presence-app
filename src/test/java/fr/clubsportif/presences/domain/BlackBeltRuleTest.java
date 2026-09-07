package fr.clubsportif.presences.domain;

import org.junit.jupiter.api.Test;

import java.time.DayOfWeek;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Encadrer certains jours suppose la ceinture noire.
 *
 * <p>La regle vient d'un club — « en semaine, il faut la noire » — mais « la
 * semaine » ne designe pas les memes jours partout. Elle est donc une donnee du
 * club, pas une constante du code, et ce test verrouille surtout cela : un club
 * qui ne declare rien n'impose rien, et aucun jour n'est reserve par defaut.</p>
 */
class BlackBeltRuleTest {

    private static Club clubAvecJoursReserves(DayOfWeek... reserves) {
        Club club = new Club();
        club.setDays(Set.of(DayOfWeek.SUNDAY, DayOfWeek.TUESDAY, DayOfWeek.THURSDAY, DayOfWeek.SATURDAY));
        club.setBlackBeltDaysSet(Set.of(reserves));
        return club;
    }

    @Test
    void unClubQuiNeDeclareRienNImposeRien() {
        Club club = clubAvecJoursReserves();

        assertFalse(club.hasBlackBeltDays());
        assertFalse(club.requiresBlackBelt(DayOfWeek.TUESDAY));
        assertTrue(club.blackBeltDaysAmong(Set.of(DayOfWeek.TUESDAY, DayOfWeek.SUNDAY)).isEmpty(),
                "aucun jour n'est reserve par defaut");
    }

    @Test
    void seulsLesJoursDeclaresSontReserves() {
        Club club = clubAvecJoursReserves(DayOfWeek.TUESDAY, DayOfWeek.THURSDAY);

        assertTrue(club.hasBlackBeltDays());
        assertTrue(club.requiresBlackBelt(DayOfWeek.TUESDAY));
        assertTrue(club.requiresBlackBelt(DayOfWeek.THURSDAY));
        assertFalse(club.requiresBlackBelt(DayOfWeek.SUNDAY));
        assertFalse(club.requiresBlackBelt(null));

        assertEquals(Set.of(DayOfWeek.TUESDAY),
                club.blackBeltDaysAmong(Set.of(DayOfWeek.SUNDAY, DayOfWeek.TUESDAY)));
        assertTrue(club.blackBeltDaysAmong(Set.of(DayOfWeek.SUNDAY)).isEmpty(),
                "encadrer le dimanche ne demande aucun grade");
        assertTrue(club.blackBeltDaysAmong(null).isEmpty());
    }

    /**
     * Grade inconnu et grade non noir ne justifient pas la meme decision : le
     * premier laisse passer avec un avertissement, le second demande une
     * derogation. Confondre les deux aurait exige une derogation pour des
     * ceintures noires tant que les grades ne sont pas saisis.
     */
    @Test
    void ignorerUnGradeNEstPasSavoirQuIlNEstPasNoir() {
        Person sansGrade = new Person();
        assertFalse(sansGrade.hasBelt());
        assertFalse(sansGrade.isBlackBelt());

        Person verte = new Person();
        verte.setBeltCategory(BeltCategory.ADULTE);
        verte.setBelt(Belt.ADULTE_VERTE);
        assertTrue(verte.hasBelt(), "son grade est connu");
        assertFalse(verte.isBlackBelt());

        Person noire = new Person();
        noire.setBeltCategory(BeltCategory.ADULTE);
        noire.setBelt(Belt.ADULTE_NOIRE);
        assertTrue(noire.hasBelt());
        assertTrue(noire.isBlackBelt());
    }

    /** Le grade se lit sur la personne, y compris pour un moniteur sans fiche eleve. */
    @Test
    void leMoniteurLitLeGradeDeSaPersonne() {
        Monitor monitor = new Monitor();
        assertFalse(monitor.hasBelt(), "sans personne, aucun grade connu");
        assertFalse(monitor.isBlackBelt());

        Person person = new Person();
        person.setFirstName("Alex");
        person.setLastName("Martin");
        person.setBeltCategory(BeltCategory.ADULTE);
        person.setBelt(Belt.ADULTE_NOIRE);
        monitor.setPerson(person);

        assertTrue(monitor.isBlackBelt());
        assertEquals("Ceinture noire", monitor.getBeltLabel());
    }
}
