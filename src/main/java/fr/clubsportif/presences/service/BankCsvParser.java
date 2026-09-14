package fr.clubsportif.presences.service;

import fr.clubsportif.presences.domain.BankCsvMapping;
import fr.clubsportif.presences.domain.Banque;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * Lecteur d'un export CSV de banque.
 *
 * <h2>Ce lecteur est un pis-aller, et le dit</h2>
 * Le CODA est normalise ; un CSV ne l'est pas. Chaque banque nomme ses colonnes
 * a sa facon, choisit son separateur, son format de date et sa maniere d'ecrire
 * un montant negatif — et change tout cela sans prevenir. Ce lecteur reconnait
 * les colonnes par leur <em>nom</em>, sur un dictionnaire de synonymes en trois
 * langues, plutot que par leur position : une colonne ajoutee au milieu ne
 * decale alors rien.
 *
 * <h2>Il refuse plutot que de deviner</h2>
 * Sans colonne de date ou de montant reconnue, il s'arrete et <strong>dit quels
 * en-tetes il a vus</strong>. C'est ce qui permet d'ajouter le synonyme
 * manquant en une ligne, au lieu de chercher pourquoi l'import a rendu des
 * lignes vides.
 */
@Service
public class BankCsvParser {

    /** Refus presentable, qui nomme ce qu'il a vu. */
    public static class CsvException extends RuntimeException {
        public CsvException(String message) {
            super(message);
        }
    }

    // Synonymes, en minuscules et sans accents, ET SANS APOSTROPHE : les
    // en-tetes sont normalises avant d'etre compares (voir normaliser), et une
    // apostrophe y devient une espace. Un synonyme qui en garde une ne peut
    // donc jamais correspondre — « date d'execution » et « montant de
    // l'operation » ne servaient a rien tant qu'ils s'ecrivaient ainsi.
    //
    // L'ORDRE COMPTE : le premier synonyme trouve gagne. La date comptable
    // vient en tete parce que c'est elle que le livre demande — c'est la date
    // a laquelle l'operation est entree dans les comptes, et donc celle qui
    // decide de l'exercice. La date valeur, elle, sert aux interets de la
    // banque et peut tomber dans l'annee suivante.
    private static final List<String> DATES = List.of(
            "date comptable", "boekingsdatum", "booking date",
            "date de comptabilisation", "date d execution", "uitvoeringsdatum", "execution date",
            "date valeur", "valutadatum", "value date",
            "date", "datum");

    private static final List<String> MONTANTS = List.of(
            "montant", "bedrag", "amount", "montant de l operation", "transactiebedrag",
            "montant eur", "bedrag eur");

    private static final List<String> DEBITS = List.of(
            "debit", "debet", "montant debit", "bedrag debet", "sortie", "uitgave");

    private static final List<String> CREDITS = List.of(
            "credit", "montant credit", "bedrag credit", "entree", "inkomst", "ontvangst");

    private static final List<String> CONTREPARTIES = List.of(
            "nom de la contrepartie", "naam tegenpartij", "nom contrepartie", "contrepartie",
            "tegenpartij", "counterparty", "beneficiaire", "begunstigde");

    private static final List<String> IBANS = List.of(
            "compte contrepartie", "iban contrepartie", "rekening tegenpartij", "tegenrekening",
            "counterparty account", "iban", "compte");

    // Le libelle du livre. « Libelles » d'abord : c'est la colonne que la
    // banque du club remplit, et c'est elle qu'on veut lire dans la colonne
    // Libelle du livre. La communication libre ne vient qu'ensuite — elle est
    // souvent vide, et une colonne vide qui gagne laisse tout le livre sans
    // libelle.
    private static final List<String> COMMUNICATIONS = List.of(
            "libelles", "libelle", "libelle des operations", "omschrijving",
            "communication", "communications", "mededeling", "vrije mededeling",
            "details du mouvement", "details", "description");

    private static final List<String> STRUCTUREES = List.of(
            "communication structuree", "gestructureerde mededeling", "structured communication");

    /**
     * La colonne qui alimente « Piece » dans le livre.
     *
     * <p>La banque n'a pas de notion de piece justificative : ce que le club y
     * met, c'est la reference qui permettra de retrouver le document. Le
     * reglage des colonnes decide, et cette liste n'est que le defaut quand
     * personne n'a regle — la devise en tete, parce que c'est la colonne
     * demandee sur l'export de ce club.</p>
     */
    private static final List<String> PIECES = List.of(
            "devise", "munt", "currency", "valuta",
            "piece", "numero de piece", "reference", "referentie", "reference du mouvement");

    /**
     * Le complement de libelle : la banque raconte l'operation dans une seconde
     * colonne, souvent bien plus bavarde que la premiere.
     *
     * <p>Elle est concatenee au libelle pour l'affichage — et <strong>jamais
     * pour l'empreinte</strong>. C'est la nuance qui compte : l'empreinte est
     * ce qui empeche un double import, et la faire dependre du texte affiche
     * revient a creer des doublons chaque fois qu'on ameliore l'affichage.</p>
     */
    private static final List<String> DETAILS = List.of(
            "details du mouvement", "details", "detail", "omschrijving detail",
            "description", "transaction details");

    private static final List<DateTimeFormatter> FORMATS_DATE = List.of(
            DateTimeFormatter.ofPattern("dd/MM/yyyy"),
            DateTimeFormatter.ofPattern("dd-MM-yyyy"),
            DateTimeFormatter.ofPattern("dd.MM.yyyy"),
            DateTimeFormatter.ISO_LOCAL_DATE,
            DateTimeFormatter.ofPattern("yyyy/MM/dd"),
            DateTimeFormatter.ofPattern("dd/MM/yy"));

    /** Lecture par reconnaissance automatique des en-tetes. */
    public List<MouvementBancaire> lire(String contenu) {
        return lire(contenu, null, null);
    }

    public List<MouvementBancaire> lire(String contenu, BankCsvMapping reglage) {
        return lire(contenu, reglage, null);
    }

    /**
     * Lecture d'un CSV bancaire.
     *
     * <h2>Trois sources, dans cet ordre</h2>
     * <ol>
     *   <li>le <strong>reglage</strong> du club pour cette banque, s'il existe :
     *       il a ete pose par quelqu'un qui avait le fichier sous les yeux, et
     *       cette connaissance-la vaut mieux que n'importe quelle liste ;</li>
     *   <li>le <strong>profil de la banque</strong> declaree, quand elle en a
     *       un : les noms d'en-tete qu'elle emploie, essayes en premier ;</li>
     *   <li>le <strong>dictionnaire general</strong>, en trois langues, pour
     *       tout ce que les deux precedents n'ont pas nomme.</li>
     * </ol>
     *
     * <p>Les trois se completent au lieu de s'exclure : un profil incomplet,
     * ou devenu faux parce que la banque a change son export, laisse la
     * reconnaissance faire le reste. Un import qui degrade vaut mieux qu'un
     * import qui refuse.</p>
     *
     * @param reglage le reglage du club pour cette banque, ou null
     * @param banque  la banque declaree a l'import, ou null si on ne la connait
     *                pas — une releve automatique, par exemple
     */
    public List<MouvementBancaire> lire(String contenu, BankCsvMapping reglage, Banque banque) {
        Fichier fichier = decouperFichier(contenu, reglage);
        Colonnes colonnes = reglage != null && reglage.isUtilisable()
                ? imposees(reglage)
                : reconnues(fichier.entetes(), banque);

        List<MouvementBancaire> mouvements = new ArrayList<>();
        for (List<String> cellules : fichier.lignes()) {
            LocalDate date = date(cellule(cellules, colonnes.date()),
                    reglage == null ? null : reglage.getDateFormat());
            Long centimes = montant(cellules, colonnes);

            // Une ligne sans date ni montant exploitables est ignoree plutot
            // que fatale : les exports se terminent souvent par une ligne de
            // total ou une ligne vide, et refuser tout le fichier pour cela
            // serait absurde.
            if (date == null || centimes == null) {
                continue;
            }

            String communication = cellule(cellules, colonnes.communication());
            String details = cellule(cellules, colonnes.details());
            String contrepartie = borne(cellule(cellules, colonnes.contrepartie()), 140);
            mouvements.add(new MouvementBancaire(
                    date,
                    centimes,
                    contrepartie != null ? contrepartie : nomDansLeTexte(communication),
                    iban(cellule(cellules, colonnes.iban())),
                    borne(communication, 300),
                    structuree(cellule(cellules, colonnes.structuree()), communication),
                    borne(cellule(cellules, colonnes.piece()), 80),
                    borne(details, 600)));
        }

        if (mouvements.isEmpty()) {
            throw new CsvException("Aucune ligne exploitable. Colonnes lues : "
                    + String.join(" | ", fichier.entetes())
                    + ". Reglez les colonnes depuis l'ecran Banque si l'en-tete n'est pas sur la "
                    + "premiere ligne, ou si les colonnes ne portent pas les noms attendus.");
        }
        return mouvements;
    }

    /**
     * Ce qu'un fichier contient, pour l'ecran de reglage : ses en-tetes et ses
     * premieres lignes. Rien n'est importe — on regarde avant de decider.
     */
    public Apercu analyser(String contenu, BankCsvMapping reglage) {
        Fichier fichier = decouperFichier(contenu, reglage);
        List<List<String>> exemples = new ArrayList<>();
        for (List<String> ligne : fichier.lignes()) {
            if (exemples.size() >= 5) {
                break;
            }
            exemples.add(ligne);
        }
        return new Apercu(fichier.entetes(), exemples, String.valueOf(fichier.separateur()));
    }

    /** Les en-tetes d'un fichier et ses premieres lignes. */
    public record Apercu(List<String> entetes, List<List<String>> exemples, String separateur) {

        public List<String> getEntetes() {
            return entetes;
        }

        public List<List<String>> getExemples() {
            return exemples;
        }

        public String getSeparateur() {
            return separateur;
        }
    }

    /** Les index de colonne retenus, quelle qu'en soit l'origine. */
    private record Colonnes(int date, int montant, int debit, int credit,
                            int contrepartie, int iban, int communication, int structuree,
                            int piece, int details) {
    }

    private record Fichier(List<String> entetes, List<List<String>> lignes, char separateur) {
    }

    /**
     * Decoupe le fichier en en-tetes et lignes, en sautant le preambule.
     *
     * <p>Plusieurs banques posent quelques lignes d'information — numero de
     * compte, periode — avant l'en-tete reel. Sans ce saut, la premiere de ces
     * lignes serait prise pour l'en-tete et rien ne serait reconnu.</p>
     */
    private Fichier decouperFichier(String contenu, BankCsvMapping reglage) {
        if (contenu == null || contenu.isBlank()) {
            throw new CsvException("Le fichier est vide.");
        }

        List<String> brutes = new ArrayList<>();
        for (String ligne : contenu.split("\\r?\\n")) {
            if (!ligne.isBlank()) {
                brutes.add(ligne);
            }
        }

        int entete = reglage == null ? 1 : Math.max(1, reglage.getHeaderLine());
        if (brutes.size() < entete + 1) {
            throw new CsvException("Le fichier ne contient pas de mouvement apres la ligne d'en-tetes ("
                    + "ligne " + entete + ").");
        }

        String ligneEntete = brutes.get(entete - 1);
        char separateur = reglage != null && reglage.getSeparator() != null && !reglage.getSeparator().isBlank()
                ? separateurDe(reglage.getSeparator())
                : separateur(ligneEntete);

        List<String> entetes = decouper(ligneEntete, separateur);
        List<List<String>> lignes = new ArrayList<>();
        for (int n = entete; n < brutes.size(); n++) {
            lignes.add(decouper(brutes.get(n), separateur));
        }
        return new Fichier(entetes, lignes, separateur);
    }

    private char separateurDe(String reglage) {
        String propre = reglage.trim();
        if ("TAB".equalsIgnoreCase(propre) || "\\t".equals(propre)) {
            return '\t';
        }
        return propre.isEmpty() ? ';' : propre.charAt(0);
    }

    private Colonnes imposees(BankCsvMapping r) {
        return new Colonnes(r.getColDate(), r.getColAmount(), r.getColDebit(), r.getColCredit(),
                r.getColCounterparty(), r.getColIban(), r.getColCommunication(), r.getColStructured(),
                r.getColDocument(), r.getColDetails());
    }

    private Colonnes reconnues(List<String> entetes, Banque banque) {
        Map<String, Integer> colonnes = new LinkedHashMap<>();
        for (int i = 0; i < entetes.size(); i++) {
            colonnes.put(normaliser(entetes.get(i)), i);
        }

        Banque.Profil profil = banque == null ? null : banque.getProfil();

        int iDate = trouver(colonnes, avec(profil == null ? null : profil.dates(), DATES));
        int iMontant = trouver(colonnes, avec(profil == null ? null : profil.montants(), MONTANTS));
        int iDebit = trouver(colonnes, avec(profil == null ? null : profil.debits(), DEBITS));
        int iCredit = trouver(colonnes, avec(profil == null ? null : profil.credits(), CREDITS));

        if (iDate < 0 || (iMontant < 0 && iDebit < 0 && iCredit < 0)) {
            throw new CsvException("Colonnes non reconnues. En-tetes lus : "
                    + String.join(" | ", entetes)
                    + ". Il faut au minimum une colonne de date et une colonne de montant. "
                    + "Reglez les colonnes depuis l'ecran Banque pour les designer vous-meme.");
        }

        // Une colonne ne sert qu'une fois. Sans cela, « Compte contrepartie »
        // repondait a la fois a la recherche d'un IBAN et — par « contrepartie »
        // en sous-chaine — a celle d'un nom : le nom de la contrepartie devenait
        // alors un numero de compte, sur toutes les lignes, en silence.
        Set<Integer> prises = new HashSet<>(List.of(iDate, iMontant, iDebit, iCredit));
        int iIban = trouver(colonnes, avec(profil == null ? null : profil.ibans(), IBANS), prises);
        prises.add(iIban);
        int iStructuree = trouver(colonnes,
                avec(profil == null ? null : profil.structurees(), STRUCTUREES), prises);
        prises.add(iStructuree);
        int iCommunication = trouver(colonnes,
                avec(profil == null ? null : profil.libelles(), COMMUNICATIONS), prises);
        prises.add(iCommunication);
        int iContrepartie = trouver(colonnes,
                avec(profil == null ? null : profil.contreparties(), CONTREPARTIES), prises);
        prises.add(iContrepartie);
        int iPiece = trouver(colonnes, avec(profil == null ? null : profil.pieces(), PIECES), prises);
        prises.add(iPiece);
        int iDetails = trouver(colonnes, avec(profil == null ? null : profil.details(), DETAILS), prises);

        return new Colonnes(iDate, iMontant, iDebit, iCredit,
                iContrepartie, iIban, iCommunication, iStructuree, iPiece, iDetails);
    }

    /**
     * Les noms de la banque devant, le dictionnaire general derriere.
     *
     * <p>C'est toute la mecanique du profil : il ne remplace pas la
     * reconnaissance, il passe devant elle. Une banque qui nomme sa colonne
     * autrement qu'annonce est donc encore reconnue par le dictionnaire, au
     * lieu de faire echouer l'import.</p>
     */
    private List<String> avec(List<String> duProfil, List<String> general) {
        if (duProfil == null || duProfil.isEmpty()) {
            return general;
        }
        List<String> tous = new ArrayList<>(duProfil);
        tous.addAll(general);
        return tous;
    }

    /**
     * Le montant, d'une colonne signee ou de deux colonnes debit / credit.
     *
     * <p>Un debit est <strong>toujours</strong> rendu negatif, meme quand la
     * banque l'ecrit sans signe dans sa colonne « Debit » : c'est la colonne qui
     * porte le sens, et le recopier tel quel ferait entrer une depense comme une
     * recette.</p>
     */
    private Long montant(List<String> cellules, Colonnes colonnes) {
        if (colonnes.montant() >= 0) {
            Long signe = centimes(cellule(cellules, colonnes.montant()));
            if (signe != null) {
                return signe;
            }
        }
        Long debit = colonnes.debit() >= 0 ? centimes(cellule(cellules, colonnes.debit())) : null;
        if (debit != null && debit != 0) {
            return -Math.abs(debit);
        }
        Long credit = colonnes.credit() >= 0 ? centimes(cellule(cellules, colonnes.credit())) : null;
        if (credit != null && credit != 0) {
            return Math.abs(credit);
        }
        return null;
    }

    /** Le separateur le plus present sur la ligne d'en-tetes. */
    private char separateur(String entete) {
        long pointsVirgules = entete.chars().filter(c -> c == ';').count();
        long virgules = entete.chars().filter(c -> c == ',').count();
        long tabulations = entete.chars().filter(c -> c == '\t').count();
        if (tabulations > pointsVirgules && tabulations > virgules) {
            return '\t';
        }
        return virgules > pointsVirgules ? ',' : ';';
    }

    /** Decoupage respectant les guillemets : une communication contient des separateurs. */
    private List<String> decouper(String ligne, char separateur) {
        List<String> cellules = new ArrayList<>();
        StringBuilder courante = new StringBuilder();
        boolean entreGuillemets = false;

        for (int i = 0; i < ligne.length(); i++) {
            char c = ligne.charAt(i);
            if (c == '"') {
                // Deux guillemets a la suite dans une cellule : un guillemet.
                if (entreGuillemets && i + 1 < ligne.length() && ligne.charAt(i + 1) == '"') {
                    courante.append('"');
                    i++;
                } else {
                    entreGuillemets = !entreGuillemets;
                }
            } else if (c == separateur && !entreGuillemets) {
                cellules.add(courante.toString().trim());
                courante.setLength(0);
            } else {
                courante.append(c);
            }
        }
        cellules.add(courante.toString().trim());
        return cellules;
    }

    private String cellule(List<String> cellules, int index) {
        if (index < 0 || index >= cellules.size()) {
            return null;
        }
        String valeur = cellules.get(index).trim();
        return valeur.isEmpty() ? null : valeur;
    }

    private int trouver(Map<String, Integer> colonnes, List<String> synonymes) {
        return trouver(colonnes, synonymes, Set.of());
    }

    /**
     * L'index d'une colonne, par egalite puis par sous-chaine.
     *
     * <p>L'egalite d'abord : « date » ne doit pas gagner sur « date valeur »
     * quand les deux existent. Les colonnes deja prises sont exclues — une
     * meme colonne ne peut pas etre a la fois l'IBAN et le nom.</p>
     */
    private int trouver(Map<String, Integer> colonnes, List<String> synonymes, Set<Integer> exclues) {
        for (String synonyme : synonymes) {
            Integer index = colonnes.get(synonyme);
            if (index != null && !exclues.contains(index)) {
                return index;
            }
        }
        for (String synonyme : synonymes) {
            for (Map.Entry<String, Integer> colonne : colonnes.entrySet()) {
                if (colonne.getKey().contains(synonyme) && !exclues.contains(colonne.getValue())) {
                    return colonne.getValue();
                }
            }
        }
        return -1;
    }

    private LocalDate date(String valeur, String formatImpose) {
        if (valeur == null) {
            return null;
        }
        String propre = valeur.trim();

        // Un format impose l'emporte : « 03/04/2026 » est ambigu, et seule la
        // personne qui connait sa banque sait si c'est mars ou avril.
        if (formatImpose != null && !formatImpose.isBlank()) {
            try {
                return LocalDate.parse(propre, DateTimeFormatter.ofPattern(formatImpose.trim()));
            } catch (RuntimeException ignore) {
                // Format mal saisi ou inapplicable : on retombe sur les formes
                // courantes plutot que de rendre le fichier illisible.
            }
        }

        for (DateTimeFormatter format : FORMATS_DATE) {
            try {
                return LocalDate.parse(propre, format);
            } catch (RuntimeException ignore) {
                // Format suivant.
            }
        }
        return null;
    }

    /**
     * Un montant, en centimes signes.
     *
     * <p>Deux ecritures coexistent : « 1.234,56 » a la belge et « 1234.56 » a
     * l'anglaise. On tranche sur le dernier separateur rencontre — c'est lui
     * qui separe les decimales, quelle que soit la convention.</p>
     */
    private Long centimes(String valeur) {
        if (valeur == null) {
            return null;
        }
        String propre = valeur.replaceAll("[\\s\\u00A0\\u20AC]", "")
                .replace("EUR", "")
                .replace("+", "");
        boolean negatif = propre.startsWith("-");
        if (negatif) {
            propre = propre.substring(1);
        }

        int virgule = propre.lastIndexOf(',');
        int point = propre.lastIndexOf('.');
        int decimal = Math.max(virgule, point);

        String entiers;
        String decimales;
        if (decimal < 0) {
            entiers = propre;
            decimales = "00";
        } else {
            entiers = propre.substring(0, decimal).replaceAll("[.,]", "");
            decimales = propre.substring(decimal + 1);
        }

        if (!entiers.matches("\\d+") || !decimales.matches("\\d{1,2}")) {
            return null;
        }
        if (decimales.length() == 1) {
            decimales = decimales + "0";
        }
        long centimes = Long.parseLong(entiers) * 100 + Long.parseLong(decimales);
        return negatif ? -centimes : centimes;
    }

    /**
     * La communication structuree, prise dans sa colonne si elle existe, sinon
     * reconnue dans la communication libre — beaucoup de banques l'y ecrivent
     * sous la forme +++123/4567/89012+++.
     */
    private String structuree(String colonne, String libre) {
        String candidat = colonne != null ? colonne : libre;
        if (candidat == null) {
            return null;
        }
        java.util.regex.Matcher m = java.util.regex.Pattern
                .compile("\\+{3}(\\d{3}/\\d{4}/\\d{5})\\+{3}|\\*{3}(\\d{3}/\\d{4}/\\d{5})\\*{3}")
                .matcher(candidat);
        if (m.find()) {
            String trouve = m.group(1) != null ? m.group(1) : m.group(2);
            return trouve.replaceAll("\\D", "");
        }
        if (colonne != null) {
            String chiffres = colonne.replaceAll("\\D", "");
            return chiffres.length() == 12 ? chiffres : null;
        }
        return null;
    }

    /**
     * Le nom de la contrepartie, extrait du recit du virement.
     *
     * <p>Plusieurs banques — ING notamment — n'ont pas de colonne pour le nom :
     * il vit dans la phrase, « Virement en euros (SEPA): ING app <strong>Vers:
     * Gaillard Matthys</strong> - BE81... ». Sans cette extraction, la colonne
     * Contrepartie du livre reste vide sur tous les virements, et le
     * rapprochement perd la moitie de ce qui l'aide.</p>
     *
     * <p>On ne prend que ce qui suit un mot d'introduction connu, et on
     * s'arrete au tiret qui precede l'IBAN ou au mot-cle suivant : deviner
     * au-dela remplirait le champ de phrases entieres.</p>
     */
    private String nomDansLeTexte(String texte) {
        if (texte == null) {
            return null;
        }
        java.util.regex.Matcher m = java.util.regex.Pattern
                .compile("(?i)\\b(?:vers|de|van|naar|beneficiaire|begunstigde)\\s*:\\s*(.+)")
                .matcher(texte);
        if (!m.find()) {
            return null;
        }
        String suite = m.group(1).trim();

        // On coupe a ce qui suit le nom : le tiret de l'IBAN, ou le mot-cle
        // suivant du recit.
        for (String fin : List.of(" - ", " Communication:", " Mededeling:", " Info personnelle:",
                " Persoonlijke info:", " Instantane le", " Referentie:", " Reference:")) {
            int coupe = suite.toLowerCase(Locale.ROOT).indexOf(fin.toLowerCase(Locale.ROOT));
            if (coupe > 0) {
                suite = suite.substring(0, coupe);
            }
        }
        suite = suite.trim();
        // Un « nom » qui est un IBAN n'est pas un nom.
        if (suite.isEmpty() || suite.length() > 140
                || suite.replaceAll("[^A-Za-z0-9]", "").matches("[A-Z]{2}\\d{2}[A-Z0-9]{10,30}")) {
            return null;
        }
        return suite;
    }

    private String iban(String valeur) {
        if (valeur == null) {
            return null;
        }
        String propre = valeur.replaceAll("[^A-Za-z0-9]", "").toUpperCase(Locale.ROOT);
        return propre.matches("[A-Z]{2}\\d{2}[A-Z0-9]{10,30}") ? propre : null;
    }

    private String borne(String valeur, int taille) {
        if (valeur == null) {
            return null;
        }
        String propre = valeur.replaceAll("\\s+", " ").trim();
        if (propre.isEmpty()) {
            return null;
        }
        return propre.length() <= taille ? propre : propre.substring(0, taille);
    }

    /** En-tete comparable : minuscules, sans accents, sans ponctuation. */
    private String normaliser(String entete) {
        String sansAccents = java.text.Normalizer
                .normalize(entete == null ? "" : entete, java.text.Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "");
        return sansAccents.toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9 ]", " ")
                .replaceAll("\\s+", " ")
                .trim();
    }
}
