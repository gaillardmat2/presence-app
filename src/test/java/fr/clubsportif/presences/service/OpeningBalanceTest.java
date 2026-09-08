package fr.clubsportif.presences.service;

import fr.clubsportif.presences.domain.Montants;
import fr.clubsportif.presences.service.OpeningBalanceService.Soldes;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * L'arithmetique des soldes : cloture = ouverture + mouvements.
 *
 * <p>C'est de l'addition, et c'est precisement pour cela qu'elle se teste : une
 * comptabilite qui ne tombe pas juste n'est pas une comptabilite, et l'erreur
 * d'un centime ne se voit qu'a la totalisation.</p>
 */
class OpeningBalanceTest {

    /** 3 412,55 en banque et 50,00 en caisse ; +456,78 et -20,00 de mouvements. */
    private static final Soldes EXERCICE =
            new Soldes(2026, true, 341255, 5000, 45678, -2000);

    @Test
    @DisplayName("La clôture est l'ouverture plus les mouvements, poste par poste")
    void cloture() {
        assertEquals(386933, EXERCICE.clotureBanque());
        assertEquals(3000, EXERCICE.clotureCaisse());
        assertEquals(389933, EXERCICE.clotureTotal());
    }

    @Test
    @DisplayName("Le total des clôtures vaut la clôture des totaux")
    void totauxCoherents() {
        assertEquals(EXERCICE.ouvertureTotal() + EXERCICE.mouvementsTotal(),
                EXERCICE.clotureTotal());
    }

    @Test
    @DisplayName("Sans ouverture saisie, la clôture ne vaut que les mouvements")
    void sansOuverture() {
        Soldes sans = new Soldes(2026, false, 0, 0, 45678, -2000);

        assertEquals(43678, sans.clotureTotal());
        assertFalse(sans.ouvertureSaisie());
    }

    @Test
    @DisplayName("Un compte à découvert existe, et s'affiche comme tel")
    void decouvert() {
        Soldes dette = new Soldes(2026, true, -12550, 0, -5000, 0);

        assertTrue(dette.isDecouvert());
        assertEquals(-17550, dette.clotureTotal());
        assertEquals("-175,50", dette.getClotureTotal());
    }

    @Test
    @DisplayName("La clôture d'un exercice devient l'ouverture du suivant, sans écart")
    void chainage() {
        Soldes avant = new Soldes(2025, true, 100000, 2000, 25000, -500);
        Soldes apres = new Soldes(2026, true,
                avant.clotureBanque(), avant.clotureCaisse(), 0, 0);

        assertEquals(125000, apres.ouvertureBanque());
        assertEquals(1500, apres.ouvertureCaisse());
        assertEquals(0, apres.ouvertureTotal() - avant.clotureTotal(), "aucun écart");
    }

    @Test
    @DisplayName("La virgule belge et le point anglais sont acceptés tous les deux")
    void lectureDUnMontant() {
        assertEquals(341255, Montants.centimes("3412,55"));
        assertEquals(341255, Montants.centimes("3412.55"));
        assertEquals(341255, Montants.centimes(" 3 412,55 "));
        assertEquals(-12550, Montants.centimes("-125,50"));
        assertEquals(5000, Montants.centimes("50"));
    }

    @Test
    @DisplayName("Un montant illisible est refusé en le citant")
    void montantIllisible() {
        assertThrows(IllegalArgumentException.class, () -> Montants.centimes("beaucoup"));
        assertThrows(IllegalArgumentException.class, () -> Montants.centimes(""));
        assertThrows(IllegalArgumentException.class, () -> Montants.centimes(null));
    }

    @Test
    @DisplayName("Le format belge, signe et centimes compris")
    void formatage() {
        assertEquals("0,00", Montants.format(0));
        assertEquals("0,07", Montants.format(7));
        assertEquals("3412,55", Montants.format(341255));
        assertEquals("-175,50", Montants.format(-17550));
    }
}
