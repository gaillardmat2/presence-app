package fr.clubsportif.presences.service;

import fr.clubsportif.presences.domain.CotisationPayee;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Le classeur reprend la liste affichee : qui a paye, qui non, sans montant. */
class CotisationExportTest {

    @Test
    void colonnesEtStatuts() {
        CotisationService.Etat etat = new CotisationService.Etat(List.of(
                new CotisationService.Ligne(fiche("Marie", "Dupont", "Élève", "Adultes"), new CotisationPayee()),
                new CotisationService.Ligne(fiche("Paul", "Martin", "Moniteur", ""), null)),
                2, 1);

        String feuille = piece(CotisationService.classeur(etat, 2025), "xl/worksheets/sheet1.xml");

        assertTrue(feuille.contains("Nom"), feuille);
        assertTrue(feuille.contains("Prénom"), feuille);
        assertTrue(feuille.contains("Rôle"), feuille);
        assertTrue(feuille.contains("Groupe"), feuille);
        assertTrue(feuille.contains("Saison"), feuille);
        assertTrue(feuille.contains("Statut"), feuille);
        assertTrue(feuille.contains("Dupont"), feuille);
        assertTrue(feuille.contains("Marie"), feuille);
        assertTrue(feuille.contains("Élève"), feuille);
        assertTrue(feuille.contains("Adultes"), feuille);
        assertTrue(feuille.contains("2025-2026"), feuille);
        assertTrue(feuille.contains("Payé"), feuille);
        assertTrue(feuille.contains("Martin"), feuille);
        assertTrue(feuille.contains("Paul"), feuille);
        assertTrue(feuille.contains("Moniteur"), feuille);
        assertTrue(feuille.contains("Non payé"), feuille);
        assertFalse(feuille.contains("Montant"), feuille);
        assertFalse(feuille.contains("EUR"), feuille);
    }

    @Test
    void leNomDeFichierPorteLeFiltre() {
        assertEquals("cotisations-aiki-ciney-adultes-2025-2026-non-payes.xlsx",
                CotisationService.nomDeFichier("Aïki Ciney", "Adultes", 2025,
                        CotisationService.Filtre.NON_PAYES));
        assertEquals("cotisations-aiki-ciney-2025-2026.xlsx",
                CotisationService.nomDeFichier("Aïki Ciney", null, 2025,
                        CotisationService.Filtre.TOUS));
    }

    private static MembreService.Fiche fiche(String prenom, String nom, String roles, String groupe) {
        return new MembreService.Fiche(
                prenom + nom, 1L, 2L, null, prenom, nom, nom + " " + prenom,
                roles, groupe, Set.of(), true, "");
    }

    private static String piece(byte[] classeur, String nom) {
        try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(classeur))) {
            ZipEntry entree;
            while ((entree = zip.getNextEntry()) != null) {
                if (entree.getName().equals(nom)) {
                    return new String(zip.readAllBytes(), StandardCharsets.UTF_8);
                }
            }
        } catch (java.io.IOException e) {
            throw new IllegalStateException(e);
        }
        throw new IllegalStateException("Piece absente du classeur : " + nom);
    }
}
