package fr.clubsportif.presences.domain;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * L'identite vit sur {@link Person}, mais reste recopiee sur les fiches parce
 * que des requetes trient encore dessus. Ce test verrouille les deux moities de
 * cette regle : une fiche rattachee <em>lit</em> la personne, et l'ecriture va
 * <em>aux deux endroits</em>. Se tromper d'une moitie donne un bogue qu'aucun
 * ecran ne montre — la fiche affiche le bon nom, et seule une liste triee
 * revele l'ancien.
 */
class PersonIdentityTest {

    private static Person personne(String prenom, String nom) {
        Person person = new Person();
        person.setFirstName(prenom);
        person.setLastName(nom);
        return person;
    }

    @Test
    void sansPersonneLaFicheGardeSesPropresColonnes() {
        // Une fiche restauree d'une sauvegarde anterieure a la table person.
        Monitor monitor = new Monitor();
        monitor.setFirstName("Alex");
        monitor.setLastName("Martin");

        assertEquals("Alex", monitor.getFirstName());
        assertEquals("Alex Martin", monitor.getFullName());
        assertEquals("AM", monitor.getInitials());
    }

    @Test
    void avecUnePersonneLaFicheLaLit() {
        Monitor monitor = new Monitor();
        monitor.setFirstName("Alex");
        monitor.setLastName("Martin");
        monitor.setPerson(personne("Alexandra", "Martin"));

        assertEquals("Alexandra Martin", monitor.getFullName());
    }

    @Test
    void ecrireVaAuxDeuxEndroits() {
        Person person = personne("Alex", "Martin");
        Monitor monitor = new Monitor();
        monitor.setPerson(person);
        monitor.setLastName("Martin-Dupont");

        assertEquals("Martin-Dupont", person.getLastName(), "la personne fait autorite");
        assertEquals("Martin-Dupont", monitor.getLastName());
    }

    /**
     * Le cas qui a motive tout ceci : monitrice le dimanche, eleve le mardi. Une
     * seule identite, deux fiches, et un nom corrige d'un cote qui se retrouve
     * de l'autre.
     */
    @Test
    void deuxFichesUneSeulePersonne() {
        Person person = personne("Alex", "Martin");

        Monitor monitor = new Monitor();
        monitor.setPerson(person);
        monitor.setFirstName("Alex");
        monitor.setLastName("Martin");

        Student student = new Student();
        student.setPerson(person);
        student.setFirstName("Alex");
        student.setLastName("Martin");

        monitor.setLastName("Martin-Dupont");
        assertEquals("Alex Martin-Dupont", student.getFullName(),
                "la fiche eleve lit la meme personne");

        student.reprendreIdentite();
        assertEquals("Martin-Dupont", student.nomEnColonne(),
                "la colonne recopiee suit, sinon les listes triees mentent");
    }

    @Test
    void laDateDeNaissanceSuitAussi() {
        Person person = personne("Alex", "Martin");
        Student student = new Student();
        student.setPerson(person);
        student.setBirthDate(LocalDate.of(2010, 3, 4));

        assertEquals(LocalDate.of(2010, 3, 4), person.getBirthDate());
        assertEquals(LocalDate.of(2010, 3, 4), student.getBirthDate());
    }

    /** Deux homonymes existent ; le pere et le fils partagent souvent le prenom. */
    @Test
    void laRessemblanceNeSuffitPasQuandLesDatesDifferent() {
        Person fils = personne("Jean", "Dupont");
        fils.setBirthDate(LocalDate.of(2012, 1, 1));
        Person pere = personne("Jean", "Dupont");
        pere.setBirthDate(LocalDate.of(1980, 1, 1));

        assertFalse(fils.ressembleA(pere), "meme nom, dates differentes : deux personnes");

        Person sansDate = personne("jean ", "DUPONT");
        assertTrue(fils.ressembleA(sansDate),
                "date inconnue d'un cote : on signale, et un humain tranche");
    }
}
