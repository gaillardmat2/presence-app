package fr.clubsportif.presences.service;

import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Le classeur de paie ne passe par aucune bibliotheque : ce qui garantit qu'il
 * s'ouvre, c'est ce test. Il verifie l'ossature de l'archive — un .xlsx a qui
 * manque une seule de ces pieces est refuse par Excel sans explication utile —
 * et les deux conversions dont un chiffre de paie depend.
 */
class PayrollExportTest {

    @Test
    void leClasseurContientLesPiecesObligatoires() {
        XlsxWriter classeur = new XlsxWriter();
        classeur.feuille("Récapitulatif").entete("Club", "Heures")
                .ligne(XlsxWriter.Cell.texte("Ciney"), XlsxWriter.Cell.decimal(1.5));
        classeur.feuille("Détail").entete("Date").ligne(XlsxWriter.Cell.date(LocalDate.of(2026, 9, 6)));

        List<String> pieces = entrees(classeur.enOctets());

        assertTrue(pieces.contains("[Content_Types].xml"), pieces.toString());
        assertTrue(pieces.contains("_rels/.rels"), pieces.toString());
        assertTrue(pieces.contains("xl/workbook.xml"), pieces.toString());
        assertTrue(pieces.contains("xl/_rels/workbook.xml.rels"), pieces.toString());
        assertTrue(pieces.contains("xl/styles.xml"), pieces.toString());
        assertTrue(pieces.contains("xl/worksheets/sheet1.xml"), pieces.toString());
        assertTrue(pieces.contains("xl/worksheets/sheet2.xml"), pieces.toString());
    }

    /**
     * Le 6 septembre 2026 vaut 46271 dans le calendrier d'Excel, qui compte les
     * jours depuis le 30 decembre 1899. Une date decalee d'un jour ne se voit
     * pas a la relecture du code ; ici, si.
     */
    @Test
    void uneDateEstEcriteEnNumeroDeSerieExcel() {
        assertEquals(46271.0, XlsxWriter.Cell.date(LocalDate.of(2026, 9, 6)).nombre(), 0.0001);
        assertEquals(1.0, XlsxWriter.Cell.date(LocalDate.of(1899, 12, 31)).nombre(), 0.0001);
    }

    /** Ce que lit le tresorier. */
    @Test
    void laDureeSeLitEnHeuresEtMinutes() {
        assertEquals("1 h 30", PayrollExportService.duree(90));
        assertEquals("2 h", PayrollExportService.duree(120));
        assertEquals("45 min", PayrollExportService.duree(45));
        assertEquals("", PayrollExportService.duree(0));
    }

    /** Ce qu'il multiplie par un taux horaire. */
    @Test
    void leTotalEnHeuresEstArrondiAuCentieme() {
        assertEquals(1.5, PayrollExportService.enHeures(90));
        assertEquals(0.75, PayrollExportService.enHeures(45));
        assertEquals(0.17, PayrollExportService.enHeures(10));
        // Rien d'encode n'est pas un temps nul : la cellule reste vide.
        assertNull(PayrollExportService.enHeures(0));
    }

    /** Une apostrophe ou un chevron dans un motif ne doit pas casser le XML. */
    @Test
    void leTexteEstEchappe() {
        XlsxWriter classeur = new XlsxWriter();
        classeur.feuille("F").entete("Motif")
                .ligne(XlsxWriter.Cell.texte("blessé <coude> & \"repos\""));
        String feuille = piece(classeur.enOctets(), "xl/worksheets/sheet1.xml");
        assertTrue(feuille.contains("&lt;coude&gt;"), feuille);
        assertTrue(feuille.contains("&amp;"), feuille);
        assertTrue(feuille.contains("&quot;repos&quot;"), feuille);
    }

    @Test
    void laSignatureReconnaitPngJpegEtWebp() {
        assertEquals("png", ClubSignatureService.format(
                new byte[] {(byte) 0x89, 0x50, 0x4E, 0x47, 0, 0, 0, 0}));
        assertEquals("jpeg", ClubSignatureService.format(
                new byte[] {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, 0}));
        byte[] webp = new byte[12];
        webp[0] = 'R';
        webp[1] = 'I';
        webp[2] = 'F';
        webp[3] = 'F';
        webp[8] = 'W';
        webp[9] = 'E';
        webp[10] = 'B';
        webp[11] = 'P';
        assertEquals("webp", ClubSignatureService.format(webp));
        assertNull(ClubSignatureService.format(new byte[] {1, 2, 3}));
    }

    /** Sans image, le classeur ne gagne pas de dessin : Excel refuse un lien mort. */
    @Test
    void sansImageLeClasseurNaPasDeDessin() {
        XlsxWriter classeur = new XlsxWriter();
        classeur.feuille("F").entete("A").ligne(XlsxWriter.Cell.texte("ok"));
        classeur.feuille("F").image(0, 0, null, "png", 10, 10);
        List<String> pieces = entrees(classeur.enOctets());
        assertTrue(pieces.stream().noneMatch(p -> p.contains("drawing") || p.startsWith("xl/media/")),
                pieces.toString());
    }

    /**
     * La signature est un PNG ancre sur la feuille, declare dans les types et
     * relie par un dessin. Deux feuilles qui portent les memes octets ne
     * dupliquent pas le fichier.
     */
    @Test
    void uneImageEstAncreeEtPartagee() {
        byte[] png = new byte[] {(byte) 0x89, 0x50, 0x4E, 0x47, 1, 2, 3};
        XlsxWriter classeur = new XlsxWriter();
        classeur.feuille("A").sansEnteteEnPremiereLigne()
                .ligne(XlsxWriter.Cell.texte("L'organisation,"))
                .image(3, 0, png, "png", 800, 200);
        classeur.feuille("B").sansEnteteEnPremiereLigne()
                .image(3, 1, png, "png", 800, 200);

        List<String> pieces = entrees(classeur.enOctets());
        assertTrue(pieces.contains("xl/media/image1.png"), pieces.toString());
        assertTrue(pieces.contains("xl/drawings/drawing1.xml"), pieces.toString());
        assertTrue(pieces.contains("xl/drawings/drawing2.xml"), pieces.toString());
        assertTrue(pieces.contains("xl/drawings/_rels/drawing1.xml.rels"), pieces.toString());
        assertTrue(pieces.contains("xl/worksheets/_rels/sheet1.xml.rels"), pieces.toString());
        assertEquals(1L, pieces.stream().filter(p -> p.startsWith("xl/media/")).count());

        String types = piece(classeur.enOctets(), "[Content_Types].xml");
        assertTrue(types.contains("Extension=\"png\""), types);
        assertTrue(types.contains("drawing+xml"), types);

        String feuille = piece(classeur.enOctets(), "xl/worksheets/sheet1.xml");
        assertTrue(feuille.contains("<drawing r:id=\"rId1\"/>"), feuille);

        String dessin = piece(classeur.enOctets(), "xl/drawings/drawing1.xml");
        assertTrue(dessin.contains("<xdr:col>3</xdr:col>"), dessin);
        assertTrue(dessin.contains("r:embed=\"rId1\""), dessin);
    }

    private String piece(byte[] classeur, String nom) {
        try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(classeur))) {
            ZipEntry entree;
            while ((entree = zip.getNextEntry()) != null) {
                if (entree.getName().equals(nom)) {
                    return new String(zip.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
                }
            }
        } catch (java.io.IOException e) {
            throw new IllegalStateException(e);
        }
        throw new IllegalStateException("Piece absente du classeur : " + nom);
    }

    private List<String> entrees(byte[] classeur) {
        List<String> noms = new ArrayList<>();
        try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(classeur))) {
            ZipEntry entree;
            while ((entree = zip.getNextEntry()) != null) {
                noms.add(entree.getName());
            }
        } catch (java.io.IOException e) {
            throw new IllegalStateException(e);
        }
        return noms;
    }
}
