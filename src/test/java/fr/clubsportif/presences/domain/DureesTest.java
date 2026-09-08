package fr.clubsportif.presences.domain;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * La lecture d'une duree de prestation.
 *
 * <p>Trois ecritures naturelles, parce qu'un moniteur qui corrige une feuille
 * pense en heures et en minutes : exiger le total en minutes demande une
 * conversion mentale a chaque ligne, et une conversion repetee finit par
 * produire un 130 la ou il fallait 90.</p>
 */
class DureesTest {

    @Test
    @DisplayName("90, 1h30 et 1:30 disent la même chose")
    void troisEcritures() {
        assertEquals(90, Durees.minutes("90"));
        assertEquals(90, Durees.minutes("1h30"));
        assertEquals(90, Durees.minutes("1:30"));
    }

    @Test
    @DisplayName("Casse, espaces et « min » sont sans effet")
    void tolerance() {
        assertEquals(90, Durees.minutes("1H30"));
        assertEquals(90, Durees.minutes(" 1 h 30 "));
        assertEquals(45, Durees.minutes("45 min"));
        assertEquals(60, Durees.minutes("1h"));
        assertEquals(120, Durees.minutes("2:00"));
    }

    @Test
    @DisplayName("Vide efface, et zéro aussi : « venu pour rien » ne s'encode pas")
    void videEfface() {
        assertNull(Durees.minutes(""));
        assertNull(Durees.minutes(null));
        assertNull(Durees.minutes("   "));
        assertNull(Durees.minutes("0"));
        assertNull(Durees.minutes("0h00"));
    }

    @Test
    @DisplayName("Une durée invraisemblable est refusée en citant la saisie")
    void refus() {
        assertThrows(IllegalArgumentException.class, () -> Durees.minutes("-30"));
        assertThrows(IllegalArgumentException.class, () -> Durees.minutes("13h"));
        assertThrows(IllegalArgumentException.class, () -> Durees.minutes("beaucoup"));
        assertThrows(IllegalArgumentException.class, () -> Durees.minutes("1h30x"));
    }

    @Test
    @DisplayName("Douze heures passent encore : c'est la limite, pas au-delà")
    void limite() {
        assertEquals(720, Durees.minutes("12h"));
    }

    @Test
    @DisplayName("L'affichage se lit, la saisie se retape")
    void affichage() {
        assertEquals("1 h 30", Durees.label(90));
        assertEquals("2 h", Durees.label(120));
        assertEquals("45 min", Durees.label(45));
        assertEquals("", Durees.label(null));

        assertEquals("1h30", Durees.saisie(90));
        assertEquals("", Durees.saisie(null));
    }

    @Test
    @DisplayName("Ce qui est réaffiché se relit à l'identique")
    void allerRetour() {
        for (int minutes : new int[] {5, 45, 60, 90, 135, 720}) {
            assertEquals(minutes, Durees.minutes(Durees.saisie(minutes)),
                    "aller-retour sur " + minutes + " minutes");
        }
    }
}
