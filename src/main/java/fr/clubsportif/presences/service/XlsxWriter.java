package fr.clubsportif.presences.service;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * Ecriture d'un classeur .xlsx, sans bibliotheque.
 *
 * <h2>Pourquoi pas Apache POI</h2>
 * POI ferait cela mieux, et pese une douzaine de megaoctets pour une poignee de
 * colonnes. Un .xlsx n'est qu'une archive zip contenant quatre fichiers XML ; ce
 * qu'il faut ici — du texte, des nombres, des dates, une ligne d'en-tete en gras
 * et un filtre — tient en deux cents lignes qu'on relit. La dette d'une
 * dependance de cette taille, sur un service qui tourne avec 512 Mo, se paie a
 * chaque demarrage.
 *
 * <h2>Ce qui est volontairement absent</h2>
 * Pas de table de chaines partagees (les textes sont ecrits en
 * clair dans la cellule : le fichier est un peu plus gros, le code beaucoup plus
 * simple), pas de fusion de cellules. Le jour ou l'un d'eux devient necessaire,
 * il vaudra mieux prendre POI que d'agrandir ceci.
 *
 * <h2>Les dates</h2>
 * Excel compte les jours depuis le 30 decembre 1899 — et non le 31, a cause d'un
 * 29 fevrier 1900 qui n'a jamais existe mais que le format perpetue. Une date
 * ecrite en texte se trierait dans le desordre et ne se soustrairait pas : elle
 * part donc en nombre, avec un format d'affichage.
 *
 * <h2>Une image, quand il le faut</h2>
 * Une signature se pose sur la convention. Une feuille sait donc ancrer une
 * image sur une cellule. Rien d'autre : pas de formes, pas de graphiques. Sans
 * octets, l'appel ne change pas le classeur — un export sans signature reste
 * un fichier que Excel ouvre.
 */
public final class XlsxWriter {

    /** Le 30 decembre 1899 : l'origine du calendrier d'Excel. Voir en-tete. */
    private static final LocalDate ORIGINE = LocalDate.of(1899, 12, 30);

    /**
     * Index dans {@code cellXfs} de styles.xml. L'ordre y est le meme, et les
     * nouveaux styles s'ajoutent <strong>a la fin</strong> : un index est une
     * position, et intercaler en decalerait silencieusement d'autres.
     */
    public enum Style {
        NORMAL(0), ENTETE(1), DATE(2), DECIMAL(3), GRAS(4), EURO(5), TITRE(6), ITALIQUE(7),
        /** Gras <em>et</em> deux decimales : un total d'heures sous une colonne d'heures. */
        DECIMAL_GRAS(8),
        /** Un taux : 0,67 s'affiche « 67 % ». */
        POURCENT(9),
        /**
         * Deux decimales, mais un zero s'affiche vide. Pour une grille de mois
         * ou les cases sans activite portent une formule : douze « 0,00 »
         * alignes noieraient les trois chiffres qui comptent.
         */
        DECIMAL_SANS_ZERO(10),
        /** Gras, en euros : un total sous une colonne de montants. */
        EURO_GRAS(11);

        final int index;

        Style(int index) {
            this.index = index;
        }
    }

    /**
     * Une cellule : du texte, un nombre, ou une formule — jamais deux a la fois.
     *
     * <h2>La formule porte aussi sa valeur</h2>
     * Une cellule de formule s'ecrit avec son resultat en cache. Sans lui, un
     * tableur qui ouvre le fichier sans recalculer — c'est le cas de plusieurs
     * visionneuses, et d'un import automatise — n'afficherait que des cases
     * vides. Le classeur demande par ailleurs un recalcul complet a l'ouverture
     * (voir {@code fullCalcOnLoad}), de sorte que le cache ne survit jamais a
     * une modification de la feuille.
     */
    public record Cell(String texte, Double nombre, String formule, Style style) {

        public static Cell texte(String valeur) {
            return new Cell(valeur == null ? "" : valeur, null, null, Style.NORMAL);
        }

        public static Cell texte(String valeur, Style style) {
            return new Cell(valeur == null ? "" : valeur, null, null, style);
        }

        public static Cell gras(String valeur) {
            return new Cell(valeur == null ? "" : valeur, null, null, Style.GRAS);
        }

        public static Cell entete(String valeur) {
            return new Cell(valeur == null ? "" : valeur, null, null, Style.ENTETE);
        }

        public static Cell nombre(Number valeur) {
            return valeur == null ? vide() : new Cell(null, valeur.doubleValue(), null, Style.NORMAL);
        }

        public static Cell decimal(Number valeur) {
            return valeur == null ? vide() : new Cell(null, valeur.doubleValue(), null, Style.DECIMAL);
        }

        public static Cell euros(Number valeur) {
            return valeur == null ? vide() : new Cell(null, valeur.doubleValue(), null, Style.EURO);
        }

        public static Cell date(LocalDate valeur) {
            if (valeur == null) {
                return vide();
            }
            return new Cell(null,
                    (double) java.time.temporal.ChronoUnit.DAYS.between(ORIGINE, valeur), null, Style.DATE);
        }

        /**
         * Une formule, sans le signe egal : {@code formule("SUM(B2:B9)", 12.5)}.
         *
         * @param expression la formule telle qu'Excel l'attend
         * @param resultat   ce qu'elle vaut au moment de l'ecriture, ou null
         */
        public static Cell formule(String expression, Number resultat, Style style) {
            if (expression == null || expression.isBlank()) {
                return vide();
            }
            String propre = expression.startsWith("=") ? expression.substring(1) : expression;
            return new Cell(null, resultat == null ? null : resultat.doubleValue(), propre, style);
        }

        public static Cell formule(String expression, Number resultat) {
            return formule(expression, resultat, Style.DECIMAL);
        }

        /**
         * Une formule dont le resultat est du texte — « 12 h 30 », « Dimanche ».
         * Le resultat en cache est ecrit comme une chaine, et non comme un
         * nombre : un tableur qui ne recalcule pas l'afficherait sinon vide.
         */
        public static Cell formuleTexte(String expression, String resultat, Style style) {
            if (expression == null || expression.isBlank()) {
                return vide();
            }
            String propre = expression.startsWith("=") ? expression.substring(1) : expression;
            return new Cell(resultat == null ? "" : resultat, null, propre, style);
        }


        public static Cell vide() {
            return new Cell("", null, null, Style.NORMAL);
        }
    }

    /**
     * Un texte tel qu'une formule l'attend : entre guillemets, ceux du texte
     * doubles. Un nom comme « Jean "Jeannot" Dupont » colle tel quel fermerait
     * la chaine au milieu, et le classeur ne s'ouvrirait plus.
     */
    public static String texteFormule(String valeur) {
        return "\"" + (valeur == null ? "" : valeur).replace("\"", "\"\"") + "\"";
    }

    /**
     * Une cellule d'une autre feuille, telle qu'une formule la designe :
     * {@code 'Détail'!$C:$C}. Le nom est celui que la feuille porte
     * reellement — voir {@link Feuille#nom()} — et non celui qu'on a demande.
     */
    public static String ref(Feuille feuille, String plage) {
        return referenceFeuille(feuille.nom) + "!" + plage;
    }

    /** Le nom d'une colonne a partir de son rang, en partant de zero : 0 donne A, 26 donne AA. */
    public static String lettre(int index) {
        return colonne(index);
    }

    /**
     * La formule qui ecrit une duree en minutes comme l'application l'ecrit :
     * « 45 min », « 2 h », « 1 h 05 », et rien pour zero.
     *
     * @param minutes une expression qui vaut un nombre entier de minutes
     */
    public static String formuleDuree(String minutes) {
        String m = "(" + minutes + ")";
        return "IF(" + m + "<=0,\"\",IF(INT(" + m + "/60)=0," + m + "&\" min\","
                + "IF(MOD(" + m + ",60)=0,INT(" + m + "/60)&\" h\","
                + "INT(" + m + "/60)&\" h \"&TEXT(MOD(" + m + ",60),\"00\"))))";
    }

    /** Ce que donne {@link #formuleDuree} pour une valeur connue : le resultat en cache. */
    public static String duree(int minutes) {
        if (minutes <= 0) {
            return "";
        }
        int heures = minutes / 60;
        int reste = minutes % 60;
        if (heures == 0) {
            return reste + " min";
        }
        return reste == 0 ? heures + " h" : heures + " h " + String.format("%02d", reste);
    }

    /**
     * La mise en page a l'impression.
     *
     * <h2>Pourquoi elle est ecrite dans le fichier</h2>
     * Sans elle, Excel imprime avec ses reglages par defaut : du A4 portrait a
     * 100 %, coupe ou bon lui semble. Un tableau un peu large part alors sur
     * deux pages dont la seconde ne porte qu'une colonne, et une convention de
     * volontariat qui depasse de trois lignes s'imprime sur deux feuilles. Le
     * reglage voyage donc avec le classeur : il s'applique des l'ouverture,
     * sans que personne ait a passer par « Mise en page ».
     *
     * @param paysage      orientation du papier
     * @param pagesLargeur pages en largeur ; 1 veut dire « tout tient dans la largeur »
     * @param pagesHauteur pages en hauteur ; <strong>0 veut dire « autant qu'il faut »</strong>,
     *                     ce qui est le bon reglage pour une liste longue — la forcer sur une
     *                     page reduirait trois cents lignes a une taille illisible
     * @param repeterEntete repete la premiere ligne en haut de chaque page imprimee
     */
    public record Impression(boolean paysage, int pagesLargeur, int pagesHauteur, boolean repeterEntete) {

        /** Une liste : tout dans la largeur, autant de pages en hauteur qu'il faut. */
        public static Impression a4Portrait() {
            return new Impression(false, 1, 0, true);
        }

        /** Idem, couche : le bon choix des que les colonnes sont nombreuses. */
        public static Impression a4Paysage() {
            return new Impression(true, 1, 0, true);
        }

        /**
         * Tout sur UNE feuille. Reserve aux documents courts — une convention,
         * une attestation : au-dela, l'ajustement rend le texte illisible.
         */
        public static Impression surUnePage() {
            return new Impression(false, 1, 1, false);
        }
    }

    /** Une feuille du classeur. */
    public static final class Feuille {

        private final String nom;
        private final List<List<Cell>> lignes = new ArrayList<>();
        private final List<ImageAncree> images = new ArrayList<>();
        private int[] largeurs = new int[0];
        private boolean enteteEnPremiereLigne = true;
        private Impression impression;

        private Feuille(String nom) {
            this.nom = nom;
        }

        /**
         * A appeler quand la premiere ligne n'est pas l'en-tete du tableau : le
         * volet fige et le filtre automatique s'y accrochent, et sur une feuille
         * qui commence par un titre ils filtreraient le titre.
         */
        public Feuille sansEnteteEnPremiereLigne() {
            this.enteteEnPremiereLigne = false;
            return this;
        }

        /**
         * Regle l'impression de cette feuille. Sans appel, le classeur sort
         * comme avant : aucun reglage, donc ceux d'Excel.
         */
        public Feuille impression(Impression reglage) {
            this.impression = reglage;
            return this;
        }

        /** Largeurs de colonnes, en caracteres. */
        public Feuille largeurs(int... valeurs) {
            this.largeurs = valeurs;
            return this;
        }

        public Feuille entete(String... colonnes) {
            List<Cell> ligne = new ArrayList<>();
            for (String colonne : colonnes) {
                ligne.add(Cell.entete(colonne));
            }
            lignes.add(ligne);
            return this;
        }

        public Feuille ligne(List<Cell> cellules) {
            lignes.add(List.copyOf(cellules));
            return this;
        }

        public Feuille ligne(Cell... cellules) {
            lignes.add(List.of(cellules));
            return this;
        }

        public Feuille ligneVide() {
            lignes.add(List.of());
            return this;
        }

        /**
         * Ancre une image sur une cellule. {@code colonne} et {@code ligne}
         * partent de zero. L'image flotte : elle ne decale pas les lignes, et
         * les lignes vides qui suivent sont ce qui lui garde sa place a
         * l'impression.
         *
         * <p>Sans octets, ou avec une taille nulle, l'appel ne fait rien. Un
         * export dont la signature n'a pas encore ete importee reste un
         * classeur valide, simplement sans image.</p>
         */
        public Feuille image(int colonne, int ligne, byte[] donnees, String extension,
                             int largeurPx, int hauteurPx) {
            if (donnees == null || donnees.length == 0 || largeurPx <= 0 || hauteurPx <= 0) {
                return this;
            }
            String ext = "jpeg".equalsIgnoreCase(extension) || "jpg".equalsIgnoreCase(extension)
                    ? "jpeg" : "png";
            long[] taille = tailleAffichee(largeurPx, hauteurPx);
            images.add(new ImageAncree(Math.max(0, colonne), Math.max(0, ligne),
                    donnees, ext, taille[0], taille[1]));
            return this;
        }

        public int nombreDeLignes() {
            return lignes.size();
        }

        /**
         * Le nom que la feuille porte reellement, une fois nettoye et rendu
         * unique. C'est lui qu'une formule doit viser : « Dupont 2 », et non
         * le « Dupont » qu'on avait demande.
         */
        public String nom() {
            return nom;
        }
    }

    /** Une image posee sur une feuille. Les tailles sont en EMU, l'unite d'Excel. */
    private record ImageAncree(int colonne, int ligne, byte[] donnees, String extension, long cx, long cy) {
    }

    /** Un fichier dans {@code xl/media}, partage entre les feuilles qui portent la meme image. */
    private static final class Media {
        final byte[] donnees;
        final String extension;
        final String nom;

        Media(byte[] donnees, String extension, int index) {
            this.donnees = donnees;
            this.extension = extension;
            this.nom = "image" + index + "." + extension;
        }
    }

    private final List<Feuille> feuilles = new ArrayList<>();

    /**
     * Le nom d'onglet est nettoye ici plutot que refuse : un classeur qui
     * s'ouvre avec un onglet renomme vaut mieux qu'un telechargement en erreur.
     *
     * <h2>Et il est rendu unique</h2>
     * Excel <strong>refuse d'ouvrir</strong> un classeur portant deux onglets
     * de meme nom. Tant que les feuilles s'appelaient « Detail » ou « Par
     * jour », la question ne se posait pas ; depuis qu'un onglet porte le nom
     * d'une personne, deux homonymes dans un meme club suffisent a produire un
     * fichier illisible. Le second devient « Dupont 2 » — la troncature a
     * trente et un caracteres est refaite apres coup, pour que le suffixe ne
     * soit pas lui-meme coupe.
     */
    public Feuille feuille(String nom) {
        Feuille feuille = new Feuille(nomDisponible(nettoyerNom(nom)));
        feuilles.add(feuille);
        return feuille;
    }

    /**
     * Range une feuille deja creee en dernier onglet.
     *
     * <p>Une formule doit connaitre le nom <em>reel</em> de la feuille qu'elle
     * vise, donc cette feuille doit exister avant elle — alors que l'ordre
     * de lecture veut parfois la source en dernier, comme un detail sous son
     * recapitulatif. On cree donc la source d'abord, puis on la range.</p>
     */
    public void placerALaFin(Feuille feuille) {
        if (feuilles.remove(feuille)) {
            feuilles.add(feuille);
        }
    }

    private String nomDisponible(String souhaite) {
        String candidat = souhaite;
        int suffixe = 2;
        while (dejaPris(candidat)) {
            String marque = " " + suffixe++;
            int place = Math.min(souhaite.length(), 31 - marque.length());
            candidat = souhaite.substring(0, Math.max(0, place)).trim() + marque;
        }
        return candidat;
    }

    private boolean dejaPris(String nom) {
        for (Feuille existante : feuilles) {
            if (existante.nom.equalsIgnoreCase(nom)) {
                return true;
            }
        }
        return false;
    }

    public byte[] enOctets() {
        List<Media> medias = new ArrayList<>();
        int[] numeroDessin = new int[feuilles.size()];
        int dessins = 0;
        for (int i = 0; i < feuilles.size(); i++) {
            if (feuilles.get(i).images.isEmpty()) {
                continue;
            }
            numeroDessin[i] = ++dessins;
            for (ImageAncree image : feuilles.get(i).images) {
                indexMedia(medias, image.donnees(), image.extension());
            }
        }

        try (ByteArrayOutputStream sortie = new ByteArrayOutputStream();
             ZipOutputStream zip = new ZipOutputStream(sortie)) {

            ecrire(zip, "[Content_Types].xml", contentTypes(medias, dessins));
            ecrire(zip, "_rels/.rels", rels());
            ecrire(zip, "xl/workbook.xml", workbook());
            ecrire(zip, "xl/_rels/workbook.xml.rels", workbookRels());
            ecrire(zip, "xl/styles.xml", styles());
            for (int i = 0; i < feuilles.size(); i++) {
                ecrire(zip, "xl/worksheets/sheet" + (i + 1) + ".xml", feuille(feuilles.get(i)));
                if (numeroDessin[i] > 0) {
                    ecrire(zip, "xl/worksheets/_rels/sheet" + (i + 1) + ".xml.rels",
                            relsFeuille(numeroDessin[i]));
                    ecrireDessin(zip, numeroDessin[i], feuilles.get(i), medias);
                }
            }
            for (Media media : medias) {
                ecrire(zip, "xl/media/" + media.nom, media.donnees);
            }
            zip.finish();
            return sortie.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException("Ecriture du classeur impossible", e);
        }
    }

    // ------------------------------------------------------------------ parts

    private String contentTypes(List<Media> medias, int dessins) {
        StringBuilder xml = new StringBuilder();
        xml.append("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>")
                .append("<Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\">")
                .append("<Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/>")
                .append("<Default Extension=\"xml\" ContentType=\"application/xml\"/>");
        boolean png = false;
        boolean jpeg = false;
        for (Media media : medias) {
            if ("jpeg".equals(media.extension)) {
                jpeg = true;
            } else {
                png = true;
            }
        }
        if (png) {
            xml.append("<Default Extension=\"png\" ContentType=\"image/png\"/>");
        }
        if (jpeg) {
            xml.append("<Default Extension=\"jpeg\" ContentType=\"image/jpeg\"/>");
        }
        xml.append("<Override PartName=\"/xl/workbook.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml\"/>")
                .append("<Override PartName=\"/xl/styles.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml\"/>");
        for (int i = 0; i < feuilles.size(); i++) {
            xml.append("<Override PartName=\"/xl/worksheets/sheet").append(i + 1)
                    .append(".xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml\"/>");
        }
        for (int d = 1; d <= dessins; d++) {
            xml.append("<Override PartName=\"/xl/drawings/drawing").append(d)
                    .append(".xml\" ContentType=\"application/vnd.openxmlformats-officedocument.drawing+xml\"/>");
        }
        return xml.append("</Types>").toString();
    }

    private String rels() {
        return "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>"
                + "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">"
                + "<Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument\" Target=\"xl/workbook.xml\"/>"
                + "</Relationships>";
    }

    private String workbook() {
        StringBuilder xml = new StringBuilder();
        xml.append("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>")
                .append("<workbook xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\" ")
                .append("xmlns:r=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships\"><sheets>");
        for (int i = 0; i < feuilles.size(); i++) {
            xml.append("<sheet name=\"").append(echapper(feuilles.get(i).nom))
                    .append("\" sheetId=\"").append(i + 1)
                    .append("\" r:id=\"rId").append(i + 1).append("\"/>");
        }
        xml.append("</sheets>");

        // La ligne d'en-tete repetee en haut de chaque page imprimee. Elle ne
        // se declare pas dans la feuille mais ici, comme un nom defini reserve
        // — c'est ainsi qu'Excel la stocke. Sans elle, la deuxieme page d'un
        // registre est un mur de cases sans nom de colonne.
        StringBuilder titres = new StringBuilder();
        for (int i = 0; i < feuilles.size(); i++) {
            Feuille feuille = feuilles.get(i);
            if (feuille.impression != null && feuille.impression.repeterEntete()
                    && feuille.enteteEnPremiereLigne && feuille.lignes.size() > 1) {
                titres.append("<definedName name=\"_xlnm.Print_Titles\" localSheetId=\"").append(i)
                        .append("\">").append(echapper(referenceFeuille(feuille.nom)))
                        .append("!$1:$1</definedName>");
            }
        }
        if (titres.length() > 0) {
            xml.append("<definedNames>").append(titres).append("</definedNames>");
        }
        // Recalcul complet a l'ouverture. Les formules sont ecrites avec leur
        // resultat en cache pour qu'une visionneuse qui ne calcule pas affiche
        // quand meme quelque chose ; ce drapeau garantit qu'un tableur, lui,
        // reprend tout a son compte — sans quoi une valeur en cache devenue
        // fausse se lirait comme la verite.
        xml.append("<calcPr calcId=\"0\" fullCalcOnLoad=\"1\"/>");
        return xml.append("</workbook>").toString();
    }

    /**
     * Le nom de la feuille tel qu'une formule le designe : entre apostrophes,
     * celles du nom doublees. « L'Envol » sans ce traitement ferme la chaine au
     * milieu du mot, et le classeur ne s'ouvre plus.
     */
    private static String referenceFeuille(String nom) {
        return "'" + nom.replace("'", "''") + "'";
    }

    private String workbookRels() {
        StringBuilder xml = new StringBuilder();
        xml.append("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>")
                .append("<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">");
        for (int i = 0; i < feuilles.size(); i++) {
            xml.append("<Relationship Id=\"rId").append(i + 1)
                    .append("\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet\" Target=\"worksheets/sheet")
                    .append(i + 1).append(".xml\"/>");
        }
        xml.append("<Relationship Id=\"rIdStyles\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles\" Target=\"styles.xml\"/>");
        return xml.append("</Relationships>").toString();
    }

    /**
     * Les deux premiers remplissages sont imposes par le format : « aucun »,
     * puis « gray125 ». Excel refuse le fichier s'ils manquent, meme inutilises.
     */
    private String styles() {
        return "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>"
                + "<styleSheet xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\">"
                + "<numFmts count=\"4\">"
                + "<numFmt numFmtId=\"164\" formatCode=\"dd/mm/yyyy\"/>"
                + "<numFmt numFmtId=\"165\" formatCode=\"0.00\"/>"
                + "<numFmt numFmtId=\"166\" formatCode=\"#,##0.00\\ &quot;€&quot;\"/>"
                // Positif ; negatif ; zero (vide) ; texte.
                + "<numFmt numFmtId=\"167\" formatCode=\"0.00;\\-0.00;;@\"/>"
                + "</numFmts>"
                + "<fonts count=\"4\">"
                + "<font><sz val=\"11\"/><color theme=\"1\"/><name val=\"Calibri\"/><family val=\"2\"/></font>"
                + "<font><b/><sz val=\"11\"/><color theme=\"1\"/><name val=\"Calibri\"/><family val=\"2\"/></font>"
                + "<font><b/><sz val=\"16\"/><color theme=\"1\"/><name val=\"Calibri\"/><family val=\"2\"/></font>"
                + "<font><i/><sz val=\"11\"/><color theme=\"1\"/><name val=\"Calibri\"/><family val=\"2\"/></font>"
                + "</fonts>"
                + "<fills count=\"3\">"
                + "<fill><patternFill patternType=\"none\"/></fill>"
                + "<fill><patternFill patternType=\"gray125\"/></fill>"
                + "<fill><patternFill patternType=\"solid\"><fgColor rgb=\"FFE7EDF5\"/><bgColor indexed=\"64\"/></patternFill></fill>"
                + "</fills>"
                + "<borders count=\"1\"><border><left/><right/><top/><bottom/><diagonal/></border></borders>"
                + "<cellStyleXfs count=\"1\"><xf numFmtId=\"0\" fontId=\"0\" fillId=\"0\" borderId=\"0\"/></cellStyleXfs>"
                // L'ordre EST l'enumeration Style : NORMAL, ENTETE, DATE,
                // DECIMAL, GRAS, EURO, TITRE, ITALIQUE, DECIMAL_GRAS, POURCENT,
                // DECIMAL_SANS_ZERO, EURO_GRAS.
                + "<cellXfs count=\"12\">"
                + "<xf numFmtId=\"0\" fontId=\"0\" fillId=\"0\" borderId=\"0\" xfId=\"0\"/>"
                + "<xf numFmtId=\"0\" fontId=\"1\" fillId=\"2\" borderId=\"0\" xfId=\"0\" applyFont=\"1\" applyFill=\"1\"/>"
                + "<xf numFmtId=\"164\" fontId=\"0\" fillId=\"0\" borderId=\"0\" xfId=\"0\" applyNumberFormat=\"1\"/>"
                + "<xf numFmtId=\"165\" fontId=\"0\" fillId=\"0\" borderId=\"0\" xfId=\"0\" applyNumberFormat=\"1\"/>"
                + "<xf numFmtId=\"0\" fontId=\"1\" fillId=\"0\" borderId=\"0\" xfId=\"0\" applyFont=\"1\"/>"
                + "<xf numFmtId=\"166\" fontId=\"0\" fillId=\"0\" borderId=\"0\" xfId=\"0\" applyNumberFormat=\"1\"/>"
                + "<xf numFmtId=\"0\" fontId=\"2\" fillId=\"0\" borderId=\"0\" xfId=\"0\" applyFont=\"1\"/>"
                + "<xf numFmtId=\"0\" fontId=\"3\" fillId=\"0\" borderId=\"0\" xfId=\"0\" applyFont=\"1\"/>"
                + "<xf numFmtId=\"165\" fontId=\"1\" fillId=\"0\" borderId=\"0\" xfId=\"0\""
                + " applyNumberFormat=\"1\" applyFont=\"1\"/>"
                // POURCENT, DECIMAL_SANS_ZERO, EURO_GRAS.
                + "<xf numFmtId=\"9\" fontId=\"0\" fillId=\"0\" borderId=\"0\" xfId=\"0\" applyNumberFormat=\"1\"/>"
                + "<xf numFmtId=\"167\" fontId=\"0\" fillId=\"0\" borderId=\"0\" xfId=\"0\" applyNumberFormat=\"1\"/>"
                + "<xf numFmtId=\"166\" fontId=\"1\" fillId=\"0\" borderId=\"0\" xfId=\"0\""
                + " applyNumberFormat=\"1\" applyFont=\"1\"/>"
                + "</cellXfs>"
                + "<cellStyles count=\"1\"><cellStyle name=\"Normal\" xfId=\"0\" builtinId=\"0\"/></cellStyles>"
                + "</styleSheet>";
    }

    private String feuille(Feuille feuille) {
        StringBuilder xml = new StringBuilder();
        xml.append("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>")
                .append("<worksheet xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\"");
        if (!feuille.images.isEmpty()) {
            xml.append(" xmlns:r=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships\"");
        }
        xml.append(">");

        // « Ajuster a » n'est actif que si la feuille le declare ici : le
        // fitToWidth de pageSetup, seul, est ignore. Les deux vont ensemble.
        if (feuille.impression != null) {
            xml.append("<sheetPr><pageSetUpPr fitToPage=\"1\"/></sheetPr>");
        }

        // La ligne d'en-tete reste visible : une paie se lit en descendant, et
        // sans cela on ne sait plus quelle colonne on regarde.
        xml.append("<sheetViews><sheetView workbookViewId=\"0\">");
        if (feuille.enteteEnPremiereLigne) {
            xml.append("<pane ySplit=\"1\" topLeftCell=\"A2\" activePane=\"bottomLeft\" state=\"frozen\"/>");
        }
        xml.append("</sheetView></sheetViews>");

        if (feuille.largeurs.length > 0) {
            xml.append("<cols>");
            for (int i = 0; i < feuille.largeurs.length; i++) {
                xml.append("<col min=\"").append(i + 1).append("\" max=\"").append(i + 1)
                        .append("\" width=\"").append(feuille.largeurs[i]).append("\" customWidth=\"1\"/>");
            }
            xml.append("</cols>");
        }

        xml.append("<sheetData>");
        for (int r = 0; r < feuille.lignes.size(); r++) {
            List<Cell> ligne = feuille.lignes.get(r);
            xml.append("<row r=\"").append(r + 1).append("\">");
            for (int c = 0; c < ligne.size(); c++) {
                cellule(xml, colonne(c) + (r + 1), ligne.get(c));
            }
            xml.append("</row>");
        }
        xml.append("</sheetData>");

        int colonnes = 0;
        for (List<Cell> ligne : feuille.lignes) {
            colonnes = Math.max(colonnes, ligne.size());
        }
        if (feuille.enteteEnPremiereLigne && colonnes > 0 && feuille.lignes.size() > 1) {
            xml.append("<autoFilter ref=\"A1:").append(colonne(colonnes - 1))
                    .append(feuille.lignes.size()).append("\"/>");
        }
        // L'ordre est impose par le schema : printOptions, pageMargins,
        // pageSetup, puis seulement le dessin. Interverti, le fichier est
        // refuse a l'ouverture — Excel ne dit pas lequel des deux manque.
        if (feuille.impression != null) {
            Impression reglage = feuille.impression;
            xml.append("<printOptions horizontalCentered=\"1\"/>");
            // En pouces, l'unite du format. Des marges serrees, parce que
            // chaque centimetre rogne sur la reduction : une convention qui
            // depasse de deux lignes tient grace a elles, sans reduction.
            xml.append("<pageMargins left=\"0.3\" right=\"0.3\" top=\"0.4\" bottom=\"0.4\" ")
                    .append("header=\"0.2\" footer=\"0.2\"/>");
            xml.append("<pageSetup paperSize=\"9\" orientation=\"")
                    .append(reglage.paysage() ? "landscape" : "portrait")
                    .append("\" fitToWidth=\"").append(Math.max(1, reglage.pagesLargeur()))
                    .append("\" fitToHeight=\"").append(Math.max(0, reglage.pagesHauteur()))
                    .append("\"/>");
        }
        if (!feuille.images.isEmpty()) {
            xml.append("<drawing r:id=\"rId1\"/>");
        }
        return xml.append("</worksheet>").toString();
    }

    private void cellule(StringBuilder xml, String reference, Cell cell) {
        int style = cell.style().index;
        if (cell.formule() != null) {
            boolean texte = cell.nombre() == null && cell.texte() != null && !cell.texte().isEmpty();
            xml.append("<c r=\"").append(reference).append("\" s=\"").append(style)
                    .append(texte ? "\" t=\"str\"><f>" : "\"><f>")
                    .append(echapper(cell.formule())).append("</f>");
            if (cell.nombre() != null) {
                xml.append("<v>").append(nombre(cell.nombre())).append("</v>");
            } else if (texte) {
                xml.append("<v>").append(echapper(cell.texte())).append("</v>");
            }
            xml.append("</c>");
            return;
        }
        if (cell.nombre() != null) {
            xml.append("<c r=\"").append(reference).append("\" s=\"").append(style).append("\"><v>")
                    .append(nombre(cell.nombre())).append("</v></c>");
            return;
        }
        if (cell.texte() == null || cell.texte().isEmpty()) {
            if (style != 0) {
                xml.append("<c r=\"").append(reference).append("\" s=\"").append(style).append("\"/>");
            }
            return;
        }
        xml.append("<c r=\"").append(reference).append("\" s=\"").append(style)
                .append("\" t=\"inlineStr\"><is><t xml:space=\"preserve\">")
                .append(echapper(cell.texte())).append("</t></is></c>");
    }

    /** Toujours le point decimal : le XML d'Excel ne connait pas la virgule. */
    private String nombre(double valeur) {
        if (valeur == Math.rint(valeur) && !Double.isInfinite(valeur)) {
            return String.valueOf((long) valeur);
        }
        return String.format(java.util.Locale.ROOT, "%.6f", valeur);
    }

    private static String colonne(int index) {
        StringBuilder nom = new StringBuilder();
        int reste = index;
        while (reste >= 0) {
            nom.insert(0, (char) ('A' + reste % 26));
            reste = reste / 26 - 1;
        }
        return nom.toString();
    }

    /**
     * Les caracteres interdits dans un nom d'onglet, et la limite de trente et
     * un caracteres, viennent du format lui-meme.
     */
    static String nettoyerNom(String nom) {
        String propre = (nom == null || nom.isBlank() ? "Feuille" : nom)
                .replaceAll("[\\[\\]:*?/\\\\]", " ").trim();
        return propre.length() > 31 ? propre.substring(0, 31) : propre;
    }

    private static String echapper(String valeur) {
        StringBuilder texte = new StringBuilder(valeur.length() + 16);
        for (int i = 0; i < valeur.length(); i++) {
            char c = valeur.charAt(i);
            switch (c) {
                case '&' -> texte.append("&amp;");
                case '<' -> texte.append("&lt;");
                case '>' -> texte.append("&gt;");
                case '"' -> texte.append("&quot;");
                case '\'' -> texte.append("&apos;");
                default -> {
                    // Les caracteres de controle rendent le fichier illisible
                    // par Excel ; une tabulation dans un motif suffirait.
                    if (c < 0x20 && c != '\t' && c != '\n' && c != '\r') {
                        texte.append(' ');
                    } else {
                        texte.append(c);
                    }
                }
            }
        }
        return texte.toString();
    }

    private void ecrire(ZipOutputStream zip, String nom, String contenu) throws IOException {
        ecrire(zip, nom, contenu.getBytes(StandardCharsets.UTF_8));
    }

    private void ecrire(ZipOutputStream zip, String nom, byte[] contenu) throws IOException {
        zip.putNextEntry(new ZipEntry(nom));
        zip.write(contenu);
        zip.closeEntry();
    }

    /**
     * 1 px a 96 dpi, et un cadre de 7 cm sur 2,8 cm. Une signature plus grande
     * est reduite en gardant ses proportions ; une plus petite reste a sa taille.
     */
    private static final long EMU_PAR_PIXEL = 9525L;
    private static final long LARGEUR_MAX = 7L * 360_000L;
    private static final long HAUTEUR_MAX = 1_008_000L;

    private static long[] tailleAffichee(int largeurPx, int hauteurPx) {
        long cx = Math.max(1, largeurPx) * EMU_PAR_PIXEL;
        long cy = Math.max(1, hauteurPx) * EMU_PAR_PIXEL;
        double echelle = Math.min(1d, Math.min((double) LARGEUR_MAX / cx, (double) HAUTEUR_MAX / cy));
        return new long[] {Math.max(1, Math.round(cx * echelle)), Math.max(1, Math.round(cy * echelle))};
    }

    private static int indexMedia(List<Media> medias, byte[] donnees, String extension) {
        for (int i = 0; i < medias.size(); i++) {
            Media media = medias.get(i);
            if (media.extension.equals(extension) && Arrays.equals(media.donnees, donnees)) {
                return i;
            }
        }
        medias.add(new Media(donnees, extension, medias.size() + 1));
        return medias.size() - 1;
    }

    private static String relsFeuille(int numeroDessin) {
        return "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>"
                + "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">"
                + "<Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/drawing\" Target=\"../drawings/drawing"
                + numeroDessin + ".xml\"/>"
                + "</Relationships>";
    }

    private void ecrireDessin(ZipOutputStream zip, int numero, Feuille feuille, List<Media> medias) throws IOException {
        StringBuilder rels = new StringBuilder();
        rels.append("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>")
                .append("<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">");
        StringBuilder xml = new StringBuilder();
        xml.append("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>")
                .append("<xdr:wsDr xmlns:xdr=\"http://schemas.openxmlformats.org/drawingml/2006/spreadsheetDrawing\" ")
                .append("xmlns:a=\"http://schemas.openxmlformats.org/drawingml/2006/main\" ")
                .append("xmlns:r=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships\">");
        int id = 1;
        for (ImageAncree image : feuille.images) {
            int media = indexMedia(medias, image.donnees(), image.extension());
            String rId = "rId" + id;
            rels.append("<Relationship Id=\"").append(rId)
                    .append("\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/image\" Target=\"../media/")
                    .append(medias.get(media).nom).append("\"/>");
            ancre(xml, id, rId, image);
            id++;
        }
        xml.append("</xdr:wsDr>");
        rels.append("</Relationships>");
        ecrire(zip, "xl/drawings/drawing" + numero + ".xml", xml.toString());
        ecrire(zip, "xl/drawings/_rels/drawing" + numero + ".xml.rels", rels.toString());
    }

    private static void ancre(StringBuilder xml, int id, String rId, ImageAncree image) {
        xml.append("<xdr:oneCellAnchor>")
                .append("<xdr:from><xdr:col>").append(image.colonne()).append("</xdr:col><xdr:colOff>0</xdr:colOff>")
                .append("<xdr:row>").append(image.ligne()).append("</xdr:row><xdr:rowOff>0</xdr:rowOff></xdr:from>")
                .append("<xdr:ext cx=\"").append(image.cx()).append("\" cy=\"").append(image.cy()).append("\"/>")
                .append("<xdr:pic><xdr:nvPicPr>")
                .append("<xdr:cNvPr id=\"").append(id).append("\" name=\"Signature\"/>")
                .append("<xdr:cNvPicPr><a:picLocks noChangeAspect=\"1\"/></xdr:cNvPicPr>")
                .append("</xdr:nvPicPr>")
                .append("<xdr:blipFill><a:blip r:embed=\"").append(rId).append("\"/>")
                .append("<a:stretch><a:fillRect/></a:stretch></xdr:blipFill>")
                .append("<xdr:spPr><a:xfrm><a:off x=\"0\" y=\"0\"/><a:ext cx=\"").append(image.cx())
                .append("\" cy=\"").append(image.cy()).append("\"/></a:xfrm>")
                .append("<a:prstGeom prst=\"rect\"><a:avLst/></a:prstGeom></xdr:spPr>")
                .append("</xdr:pic><xdr:clientData/></xdr:oneCellAnchor>");
    }
}
