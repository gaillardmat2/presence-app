package fr.clubsportif.presences.domain;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * La saison va de septembre a aout, et ne se confond pas avec l'exercice.
 */
class SeasonTest {

    @Test
    @DisplayName("Septembre ouvre la saison de son annee")
    void septembreOuvre() {
        assertEquals(2025, Season.of(LocalDate.of(2025, 9, 1)));
    }

    @Test
    @DisplayName("Le 31 aout appartient encore a la saison precedente")
    void aoutFerme() {
        assertEquals(2024, Season.of(LocalDate.of(2025, 8, 31)));
    }

    @Test
    @DisplayName("Janvier appartient a la saison entamee en septembre")
    void janvierSuitSeptembre() {
        assertEquals(2024, Season.of(LocalDate.of(2025, 1, 15)));
    }

    @Test
    @DisplayName("Une cotisation de septembre 2025 : exercice 2025, saison 2025-2026")
    void exerciceEtSaisonNeSontPasLaMemeChose() {
        LocalDate versement = LocalDate.of(2025, 9, 20);

        assertEquals(2025, versement.getYear(), "l'exercice comptable, en annee civile");
        assertEquals("2025-2026", Season.label(Season.of(versement)), "la saison sportive");
    }

    @Test
    @DisplayName("Les bornes d'une saison")
    void bornes() {
        assertEquals(LocalDate.of(2025, 9, 1), Season.debut(2025));
        assertEquals(LocalDate.of(2026, 8, 31), Season.fin(2025));
    }

    @Test
    @DisplayName("Une saison aberrante vaut la saison en cours")
    void parseTolerante() {
        assertEquals(Season.courante(), Season.parse(null));
        assertEquals(Season.courante(), Season.parse(1900));
        assertEquals(Season.courante(), Season.parse(Season.courante() + 5));
        assertEquals(Season.courante() - 1, Season.parse(Season.courante() - 1));
    }
}
