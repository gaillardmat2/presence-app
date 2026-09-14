package fr.clubsportif.presences.service;

import org.junit.jupiter.api.Test;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * L'orientation d'une photo se verifie ici et nulle part ailleurs.
 *
 * <p>Une rotation fausse ne fait pas echouer un import : elle rend une photo de
 * travers, et sur un ecran de telephone on met un moment a s'en convaincre.
 * Quatre des huit cas de la norme comportent un miroir, et une implementation
 * qui les traite comme de simples rotations retourne le visage — la difference
 * ne se voit que sur une image dissymetrique, ce que les photos de portrait ne
 * sont pas assez pour alerter.
 *
 * <p>D'ou une image temoin de 4x2 avec deux pixels de couleur dans deux coins
 * differents : elle distingue les huit cas les uns des autres, ce qu'aucune
 * image symetrique ne ferait.</p>
 */
class OrientationExifTest {

    private static final int ROUGE = 0xFF0000;
    private static final int BLEU = 0x0000FF;

    /** 4x2, rouge au coin haut-gauche, bleu au coin haut-droit. */
    private BufferedImage temoin() {
        BufferedImage image = new BufferedImage(4, 2, BufferedImage.TYPE_INT_RGB);
        for (int x = 0; x < 4; x++) {
            for (int y = 0; y < 2; y++) {
                image.setRGB(x, y, 0xFFFFFF);
            }
        }
        image.setRGB(0, 0, ROUGE);
        image.setRGB(3, 0, BLEU);
        return image;
    }

    private String ou(BufferedImage image, int couleur) {
        for (int y = 0; y < image.getHeight(); y++) {
            for (int x = 0; x < image.getWidth(); x++) {
                if ((image.getRGB(x, y) & 0xFFFFFF) == couleur) {
                    return "(" + x + "," + y + ")";
                }
            }
        }
        return "PERDU";
    }

    private void verifier(int orientation, int largeur, int hauteur, String rouge, String bleu) {
        BufferedImage r = OrientationExif.redresser(temoin(), orientation);
        assertEquals(largeur, r.getWidth(), "largeur, orientation " + orientation);
        assertEquals(hauteur, r.getHeight(), "hauteur, orientation " + orientation);
        assertEquals(rouge, ou(r, ROUGE), "coin haut-gauche, orientation " + orientation);
        assertEquals(bleu, ou(r, BLEU), "coin haut-droit, orientation " + orientation);
    }

    @Test
    void les_huit_orientations_placent_les_coins_au_bon_endroit() {
        verifier(1, 4, 2, "(0,0)", "(3,0)");   // telle quelle
        verifier(2, 4, 2, "(3,0)", "(0,0)");   // miroir horizontal
        verifier(3, 4, 2, "(3,1)", "(0,1)");   // demi-tour
        verifier(4, 4, 2, "(0,1)", "(3,1)");   // miroir vertical
        verifier(5, 2, 4, "(0,0)", "(0,3)");   // transposee
        verifier(6, 2, 4, "(1,0)", "(1,3)");   // quart de tour horaire
        verifier(7, 2, 4, "(1,3)", "(1,0)");   // transverse
        verifier(8, 2, 4, "(0,3)", "(0,0)");   // quart de tour antihoraire
    }

    @Test
    void les_orientations_en_quart_de_tour_echangent_largeur_et_hauteur() {
        for (int orientation = 5; orientation <= 8; orientation++) {
            BufferedImage r = OrientationExif.redresser(temoin(), orientation);
            assertEquals(2, r.getWidth(), "orientation " + orientation);
            assertEquals(4, r.getHeight(), "orientation " + orientation);
        }
    }

    @Test
    void l_etiquette_se_lit_dans_les_deux_ordres_d_octets() throws IOException {
        for (int valeur = 1; valeur <= 8; valeur++) {
            assertEquals(valeur, OrientationExif.lire(jpeg(valeur, true)), "gros-boutiste " + valeur);
            assertEquals(valeur, OrientationExif.lire(jpeg(valeur, false)), "petit-boutiste " + valeur);
        }
    }

    /**
     * Tout ce qui n'est pas compris rend 1. Un lecteur d'EXIF qui se trompe doit
     * laisser l'image tranquille, jamais la tourner au hasard.
     */
    @Test
    void une_entree_douteuse_ne_fait_pas_tourner_l_image() throws IOException {
        assertEquals(1, OrientationExif.lire(null));
        assertEquals(1, OrientationExif.lire(new byte[0]));
        assertEquals(1, OrientationExif.lire(new byte[] {1, 2, 3, 4, 5}));
        assertEquals(1, OrientationExif.lire(new byte[] {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xD9}));
        assertEquals(1, OrientationExif.lire(new byte[] {
                (byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE1, 0, 20, 'E', 'x', 'i', 'f', 0, 0}));
        assertEquals(1, OrientationExif.lire(jpeg(9, true)), "valeur hors norme");
        assertEquals(1, OrientationExif.lire(jpeg(0, true)), "valeur hors norme");
    }

    // ------------------------------------------------------------- fabrique

    /** Un JPEG minimal — SOI, APP1 Exif, EOI — portant l'etiquette Orientation. */
    private byte[] jpeg(int orientation, boolean grosBoutiste) throws IOException {
        ByteArrayOutputStream tiff = new ByteArrayOutputStream();
        tiff.write(grosBoutiste ? 0x4D : 0x49);
        tiff.write(grosBoutiste ? 0x4D : 0x49);
        ecrire16(tiff, 42, grosBoutiste);
        ecrire32(tiff, 8, grosBoutiste);              // IFD0 juste apres l'entete
        ecrire16(tiff, 1, grosBoutiste);              // une entree
        ecrire16(tiff, 0x0112, grosBoutiste);         // tag Orientation
        ecrire16(tiff, 3, grosBoutiste);              // type SHORT
        ecrire32(tiff, 1, grosBoutiste);              // un element
        ecrire16(tiff, orientation, grosBoutiste);    // la valeur
        ecrire16(tiff, 0, grosBoutiste);              // bourrage du champ valeur
        ecrire32(tiff, 0, grosBoutiste);              // pas d'IFD suivante

        byte[] bloc = tiff.toByteArray();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write(0xFF);
        out.write(0xD8);
        out.write(0xFF);
        out.write(0xE1);
        int taille = 2 + 6 + bloc.length;
        out.write((taille >> 8) & 0xFF);
        out.write(taille & 0xFF);
        out.write(new byte[] {'E', 'x', 'i', 'f', 0, 0});
        out.write(bloc);
        out.write(0xFF);
        out.write(0xD9);
        return out.toByteArray();
    }

    private void ecrire16(ByteArrayOutputStream out, int valeur, boolean gros) {
        if (gros) {
            out.write((valeur >> 8) & 0xFF);
            out.write(valeur & 0xFF);
        } else {
            out.write(valeur & 0xFF);
            out.write((valeur >> 8) & 0xFF);
        }
    }

    private void ecrire32(ByteArrayOutputStream out, int valeur, boolean gros) {
        if (gros) {
            out.write((valeur >> 24) & 0xFF);
            out.write((valeur >> 16) & 0xFF);
            out.write((valeur >> 8) & 0xFF);
            out.write(valeur & 0xFF);
        } else {
            out.write(valeur & 0xFF);
            out.write((valeur >> 8) & 0xFF);
            out.write((valeur >> 16) & 0xFF);
            out.write((valeur >> 24) & 0xFF);
        }
    }
}
