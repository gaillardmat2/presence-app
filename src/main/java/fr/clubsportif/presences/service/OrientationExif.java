package fr.clubsportif.presences.service;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.AffineTransform;
import java.awt.image.BufferedImage;

/**
 * Redresse une photo selon l'orientation que l'appareil a inscrite dedans.
 *
 * <h2>Le probleme, et pourquoi il ne se voit qu'apres l'envoi</h2>
 * Un telephone tenu a la verticale n'enregistre pas une image verticale. Son
 * capteur est monte dans un sens et un seul : il ecrit toujours les pixels en
 * paysage, puis ajoute dans l'en-tete EXIF une etiquette
 * <strong>Orientation</strong> qui dit « a l'affichage, tourne d'un quart de
 * tour ». La galerie du telephone la lit, le navigateur la lit, l'apercu avant
 * envoi la lit — tout le monde la lit, et la photo parait droite partout.
 *
 * <p>Tout le monde sauf {@code ImageIO.read}, qui rend la grille de pixels
 * telle qu'elle est ecrite et ignore l'etiquette. Le serveur recadrait donc une
 * image couchee, la reencodait en JPEG — perdant l'etiquette au passage — et
 * renvoyait une photo definitivement tournee. D'ou l'impression que le serveur
 * « fait pivoter » les photos : il ne les tourne pas, il est le seul a ne pas
 * les redresser.
 *
 * <h2>Le recadrage aussi etait faux</h2>
 * La consequence la moins visible est la pire : le carre etait decoupe au
 * centre d'une image couchee. Sur un portrait, cela prend une bande horizontale
 * au milieu du corps plutot que le visage. Redresser avant de recadrer corrige
 * les deux d'un coup.
 *
 * <h2>Pas de bibliotheque pour six octets</h2>
 * L'etiquette se lit dans le segment APP1 d'un JPEG, a un emplacement fixe et
 * documente. Ajouter une dependance d'extraction de metadonnees pour aller
 * chercher un entier entre 1 et 8 aurait coute plus cher a maintenir que ces
 * quarante lignes. Tout ce qui n'est pas compris rend 1 — « ne touche a
 * rien » — - un lecteur d'EXIF qui se trompe doit laisser l'image tranquille,
 * jamais la tourner au hasard.
 */
public final class OrientationExif {

    private OrientationExif() {
    }

    /** Aucune rotation : la valeur rendue chaque fois qu'on n'est pas certain. */
    public static final int NORMALE = 1;

    /**
     * L'etiquette Orientation du fichier, entre 1 et 8, ou 1 par defaut.
     *
     * <p>Un PNG n'en porte pas et rend 1 sans qu'il y ait rien a signaler :
     * c'est un format sans EXIF, pas un fichier abime.</p>
     */
    public static int lire(byte[] octets) {
        if (octets == null || octets.length < 4) {
            return NORMALE;
        }
        // SOI : tout JPEG commence par FF D8. Sinon, ce n'est pas un JPEG.
        if ((octets[0] & 0xFF) != 0xFF || (octets[1] & 0xFF) != 0xD8) {
            return NORMALE;
        }

        int i = 2;
        while (i + 4 <= octets.length) {
            if ((octets[i] & 0xFF) != 0xFF) {
                return NORMALE;
            }
            int marqueur = octets[i + 1] & 0xFF;

            // Marqueurs sans charge utile.
            if (marqueur == 0xD8 || marqueur == 0x01 || (marqueur >= 0xD0 && marqueur <= 0xD7)) {
                i += 2;
                continue;
            }
            // SOS ou EOI : les en-tetes sont finis, l'EXIF n'y est pas.
            if (marqueur == 0xDA || marqueur == 0xD9) {
                return NORMALE;
            }

            int taille = ((octets[i + 2] & 0xFF) << 8) | (octets[i + 3] & 0xFF);
            if (taille < 2 || i + 2 + taille > octets.length) {
                return NORMALE;
            }

            // APP1 portant « Exif\0\0 ». Le bloc TIFF commence juste apres.
            if (marqueur == 0xE1 && taille >= 14
                    && octets[i + 4] == 'E' && octets[i + 5] == 'x'
                    && octets[i + 6] == 'i' && octets[i + 7] == 'f'
                    && octets[i + 8] == 0) {
                return dansLeTiff(octets, i + 10, i + 2 + taille);
            }
            i += 2 + taille;
        }
        return NORMALE;
    }

    /** Le bloc TIFF de l'EXIF : entete d'ordre des octets, puis la premiere IFD. */
    private static int dansLeTiff(byte[] octets, int debut, int fin) {
        if (debut + 8 > fin || debut + 8 > octets.length) {
            return NORMALE;
        }
        boolean grosBoutiste;
        int b0 = octets[debut] & 0xFF;
        int b1 = octets[debut + 1] & 0xFF;
        if (b0 == 0x4D && b1 == 0x4D) {
            grosBoutiste = true;
        } else if (b0 == 0x49 && b1 == 0x49) {
            grosBoutiste = false;
        } else {
            return NORMALE;
        }
        if (lire16(octets, debut + 2, grosBoutiste) != 42) {
            return NORMALE;
        }

        long deplacement = lire32(octets, debut + 4, grosBoutiste);
        long ifd = debut + deplacement;
        if (ifd < debut || ifd + 2 > fin) {
            return NORMALE;
        }

        int entrees = lire16(octets, (int) ifd, grosBoutiste);
        for (int e = 0; e < entrees; e++) {
            int p = (int) ifd + 2 + e * 12;
            if (p + 12 > fin || p + 12 > octets.length) {
                return NORMALE;
            }
            if (lire16(octets, p, grosBoutiste) == 0x0112) {
                // Un SHORT tient dans les deux premiers octets du champ valeur.
                int valeur = lire16(octets, p + 8, grosBoutiste);
                return valeur >= 1 && valeur <= 8 ? valeur : NORMALE;
            }
        }
        return NORMALE;
    }

    private static int lire16(byte[] o, int p, boolean gros) {
        int a = o[p] & 0xFF;
        int b = o[p + 1] & 0xFF;
        return gros ? (a << 8) | b : (b << 8) | a;
    }

    private static long lire32(byte[] o, int p, boolean gros) {
        long a = o[p] & 0xFFL;
        long b = o[p + 1] & 0xFFL;
        long c = o[p + 2] & 0xFFL;
        long d = o[p + 3] & 0xFFL;
        return gros ? (a << 24) | (b << 16) | (c << 8) | d
                    : (d << 24) | (c << 16) | (b << 8) | a;
    }

    /**
     * Rend l'image telle qu'elle doit etre vue.
     *
     * <p>Les huit cas de la norme sont couverts, y compris les quatre qui
     * comportent un miroir. Ils sont rares — un appareil photo a l'endroit ne
     * les produit pas — mais les traiter comme une rotation simple retournerait
     * le visage, ce qui se remarque tout de suite sur du texte ou un logo.</p>
     *
     * <p>Les orientations 5 a 8 echangent largeur et hauteur : c'est le point
     * ou une implementation trop rapide dessine dans un cadre aux mauvaises
     * dimensions et coupe la moitie de la photo.</p>
     */
    public static BufferedImage redresser(BufferedImage image, int orientation) {
        if (image == null || orientation <= NORMALE || orientation > 8) {
            return image;
        }
        int l = image.getWidth();
        int h = image.getHeight();
        boolean quartDeTour = orientation >= 5;
        int cibleL = quartDeTour ? h : l;
        int cibleH = quartDeTour ? l : h;

        AffineTransform t = new AffineTransform();
        switch (orientation) {
            case 2 -> {
                t.scale(-1, 1);
                t.translate(-l, 0);
            }
            case 3 -> t.rotate(Math.PI, l / 2.0, h / 2.0);
            case 4 -> {
                t.scale(1, -1);
                t.translate(0, -h);
            }
            case 5 -> {
                t.rotate(-Math.PI / 2);
                t.scale(-1, 1);
            }
            case 6 -> {
                t.translate(h, 0);
                t.rotate(Math.PI / 2);
            }
            case 7 -> {
                t.scale(-1, 1);
                t.translate(-h, 0);
                t.translate(0, l);
                t.rotate(3 * Math.PI / 2);
            }
            case 8 -> {
                t.translate(0, l);
                t.rotate(3 * Math.PI / 2);
            }
            default -> {
                return image;
            }
        }

        BufferedImage sortie = new BufferedImage(cibleL, cibleH, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = sortie.createGraphics();
        try {
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,
                    RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
            // Le fond blanc sert aux PNG transparents, qui deviendraient noirs
            // une fois encodes en JPEG.
            g.setColor(Color.WHITE);
            g.fillRect(0, 0, cibleL, cibleH);
            g.drawImage(image, t, null);
        } finally {
            g.dispose();
        }
        return sortie;
    }

    /** Lecture de l'etiquette et redressement, en une fois. */
    public static BufferedImage redresser(BufferedImage image, byte[] octetsDOrigine) {
        return redresser(image, lire(octetsDOrigine));
    }
}
