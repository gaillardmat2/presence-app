package fr.clubsportif.presences.service;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/** La saison suivante s'ouvre aux paiements le 1er juin, pas avant. */
class CotisationSaisonTest {

    @Test
    void fermeeFinMai() {
        assertNull(CotisationService.saisonSuivanteOuverte(LocalDate.of(2026, 5, 31)));
    }

    @Test
    void ouverteLePremierJuin() {
        assertEquals(2026, CotisationService.saisonSuivanteOuverte(LocalDate.of(2026, 6, 1)));
    }

    @Test
    void ouverteFinAout() {
        assertEquals(2026, CotisationService.saisonSuivanteOuverte(LocalDate.of(2026, 8, 31)));
    }

    @Test
    void refermeeEnSeptembreQuandLaSaisonCommence() {
        // Le 1er septembre, 2026-2027 devient la saison courante ; la suivante,
        // 2027-2028, n'ouvrira qu'en juin 2027.
        assertNull(CotisationService.saisonSuivanteOuverte(LocalDate.of(2026, 9, 1)));
    }
}
