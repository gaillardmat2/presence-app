package fr.clubsportif.presences;

import fr.clubsportif.presences.domain.AttendanceStatus;
import fr.clubsportif.presences.domain.Student;
import fr.clubsportif.presences.domain.TrainingGroup;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Deux regles metier qui decident du declenchement des alertes :
 * ce qui compte comme une presence, et ce qui rend un eleve joignable.
 */
class AttendanceStatusTest {

    @Test
    void un_retard_compte_comme_une_presence_pas_une_absence_excusee() {
        assertTrue(AttendanceStatus.PRESENT.isCountsAsPresent());
        assertTrue(AttendanceStatus.LATE.isCountsAsPresent());
        assertFalse(AttendanceStatus.ABSENT.isCountsAsPresent());
        assertFalse(AttendanceStatus.EXCUSED.isCountsAsPresent());
    }

    @Test
    void les_coordonnees_sont_completes_avec_un_nom_et_un_moyen_de_contact() {
        Student student = student();
        assertFalse(student.isContactComplete());

        student.setGuardianName("Sophie Bouchard");
        assertFalse(student.isContactComplete(), "un nom seul ne suffit pas a joindre la famille");

        student.setGuardianPhone("0612345678");
        assertTrue(student.isContactComplete());
    }

    @Test
    void un_e_mail_d_eleve_suffit_comme_moyen_de_contact() {
        Student student = student();
        student.setGuardianName("Sophie Bouchard");
        student.setStudentEmail("lina@exemple.fr");

        assertTrue(student.isContactComplete());
    }

    private Student student() {
        Student student = new Student();
        student.setFirstName("Lina");
        student.setLastName("Bouchard");
        student.setGroup(new TrainingGroup());
        return student;
    }
}
