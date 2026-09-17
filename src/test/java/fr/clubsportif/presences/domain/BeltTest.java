package fr.clubsportif.presences.domain;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Les deux cursus de grades.
 *
 * <p>Ce qui se verrouille ici n'est pas la liste — elle se relit — mais le fait
 * que « ceinture blanche » existe des deux cotes sans etre la meme chose. Une
 * seule constante partagee aurait rendu impossible de dire, en regardant une
 * fiche, quelle progression l'eleve suit.</p>
 */
class BeltTest {

    @Test
    void lesDeuxCursusOntLeursGradesEtDansLOrdre() {
        List<Belt> enfants = Belt.of(BeltCategory.ENFANT);
        List<Belt> adultes = Belt.of(BeltCategory.ADULTE);

        assertEquals(7, enfants.size());
        // Sept aussi chez les adultes depuis que la jaune y a retrouve sa place :
        // blanche, jaune, orange, verte, bleue, marron, noire.
        assertEquals(7, adultes.size());
        assertEquals(Belt.ADULTE_JAUNE, adultes.get(1));

        assertEquals(Belt.ENFANT_BLANCHE, enfants.get(0));
        assertEquals(Belt.ENFANT_JAUNE_2_ORANGE, enfants.get(enfants.size() - 1));
        assertEquals(Belt.ADULTE_BLANCHE, adultes.get(0));
        assertEquals(Belt.ADULTE_NOIRE, adultes.get(adultes.size() - 1));

        for (int i = 1; i < enfants.size(); i++) {
            assertTrue(enfants.get(i).getRank() > enfants.get(i - 1).getRank(),
                    "la progression enfant doit etre ordonnee");
        }
        for (int i = 1; i < adultes.size(); i++) {
            assertTrue(adultes.get(i).getRank() > adultes.get(i - 1).getRank(),
                    "la progression adulte doit etre ordonnee");
        }
    }

    /**
     * Meme libelle, deux grades distincts. C'est la categorie qui leve
     * l'ambiguite, et elle est toujours affichee a cote.
     */
    @Test
    void laBlancheEnfantNEstPasLaBlancheAdulte() {
        assertEquals("Ceinture blanche", Belt.ENFANT_BLANCHE.getLabel());
        assertEquals("Ceinture blanche", Belt.ADULTE_BLANCHE.getLabel());
        assertFalse(Belt.ENFANT_BLANCHE == Belt.ADULTE_BLANCHE);
        assertEquals("Ceinture blanche (Enfant)", Belt.ENFANT_BLANCHE.getFullLabel());
        assertEquals("Ceinture blanche (Adulte)", Belt.ADULTE_BLANCHE.getFullLabel());
    }

    /**
     * La regle du module Cours : une technique vue pour une ceinture est connue
     * de toutes celles au-dessus.
     */
    @Test
    void auMoinsClasseALInterieurDUnCursusEtPasEntreDeux() {
        assertTrue(Belt.ADULTE_NOIRE.auMoins(Belt.ADULTE_BLANCHE));
        assertTrue(Belt.ADULTE_ORANGE.auMoins(Belt.ADULTE_JAUNE));
        assertTrue(Belt.ADULTE_BLANCHE.auMoins(Belt.ADULTE_BLANCHE), "un grade se vaut lui-meme");
        assertFalse(Belt.ADULTE_BLANCHE.auMoins(Belt.ADULTE_NOIRE));

        // Entre cursus, aucun classement : la reponse prudente est « non ».
        assertFalse(Belt.ADULTE_NOIRE.auMoins(Belt.ENFANT_BLANCHE));
        assertFalse(Belt.ENFANT_JAUNE.auMoins(Belt.ADULTE_BLANCHE));
        assertFalse(Belt.ADULTE_NOIRE.auMoins(null));
    }

    /** La noire ouvrira l'encadrement en semaine ; aucun grade enfant ne le fait. */
    @Test
    void seuleLaNoireEstLaNoire() {
        assertTrue(Belt.ADULTE_NOIRE.isNoire());
        assertFalse(Belt.ADULTE_MARRON.isNoire());
        for (Belt belt : Belt.of(BeltCategory.ENFANT)) {
            assertFalse(belt.isNoire(), belt.name() + " ne doit pas passer pour une noire");
        }
    }

    @Test
    void uneValeurInconnueVautAucunGrade() {
        assertNull(Belt.parse(null));
        assertNull(Belt.parse("  "));
        assertNull(Belt.parse("CEINTURE_ROSE"));
        assertEquals(Belt.ADULTE_VERTE, Belt.parse(" ADULTE_VERTE "));
    }

    /** « Pas de grade connu » et « ceinture blanche » sont deux etats differents. */
    @Test
    void uneFicheSansGradeLeDitPlutotQueDInventer() {
        Student eleve = new Student();
        assertFalse(eleve.hasBelt());
        assertEquals("Grade non renseigne", eleve.getBeltLabel());

        eleve.setBeltCategory(BeltCategory.ENFANT);
        assertEquals("Aucune ceinture enregistree", eleve.getBeltLabel());

        eleve.setBelt(Belt.ENFANT_JAUNE);
        assertTrue(eleve.hasBelt());
        assertEquals("Ceinture jaune", eleve.getBeltLabel());
    }
}
