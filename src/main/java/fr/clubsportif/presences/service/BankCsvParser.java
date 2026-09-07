package fr.clubsportif.presences.service;

import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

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

    // Synonymes, en minuscules et sans accents. Francais, neerlandais, anglais :
    // un club belge recevra l'un des trois selon la langue de son contrat.
    private static final List<String> DATES = List.of(
            "date valeur", "valutadatum", "value date", "date d'execution", "uitvoeringsdatum",
            "date", "datum", "boekingsdatum", "date comptable", "execution date");

    private static final List<String> MONTANTS = List.of(
            "montant", "bedrag", "amount", "montant de l'operation", "transactiebedrag",
            "montant eur", "bedrag eur");

    private static final List<String> CONTREPARTIES = List.of(
            "contrepartie", "nom de la contrepartie", "tegenpartij", "naam tegenpartij",
            "counterparty", "beneficiaire", "begunstigde", "nom", "naam", "libelle", "omschrijving");

    private static final List<String> IBANS = List.of(
            "compte contrepartie", "iban contrepartie", "rekening tegenpartij", "tegenrekening",
            "counterparty account", "iban", "compte");

    private static final List<String> COMMUNICATIONS = List.of(
            "communication", "mededeling", "details", "description", "communications",
            "vrije mededeling", "libelle des operations");

    private static final List<String> STRUCTUREES = List.of(
            "communication structuree", "gestructureerde mededeling", "structured communication");

    private static final List<DateTimeFormatter> FORMATS_DATE = List.of(
            DateTimeFormatter.ofPattern("dd/MM/yyyy"),
            DateTimeFormatter.ofPattern("dd-MM-yyyy"),
            DateTimeFormatter.ofPattern("dd.MM.yyyy"),
            DateTimeFormatter.ISO_LOCAL_DATE,
            DateTimeFormatter.ofPattern("yyyy/MM/dd"),
            DateTimeFormatter.ofPattern("dd/MM/yy"));

    public List<MouvementBancaire> lire(String contenu) {
        if (contenu == null || contenu.isBlank()) {
            throw new CsvException("Le fichier est vide.");
        }

        List<String> lignes = new ArrayList<>();
        for (String ligne : contenu.split("\\r?\\n")) {
            if (!ligne.isBlank()) {
                lignes.add(ligne);
            }
        }
        if (lignes.size() < 2) {
            throw new CsvException("Le fichier ne contient qu'une ligne : il manque les mouvements.");
        }

        char separateur = separateur(lignes.get(0));
        List<String> entetes = decouper(lignes.get(0), separateur);

        Map<String, Integer> colonnes = new LinkedHashMap<>();
        for (int i = 0; i < entetes.size(); i++) {
            colonnes.put(normaliser(entetes.get(i)), i);
        }

        int iDate = trouver(colonnes, DATES);
        int iMontant = trouver(colonnes, MONTANTS);
        if (iDate < 0 || iMontant < 0) {
            throw new CsvException("Colonnes non reconnues. En-tetes lus : "
                    + String.join(" | ", entetes)
                    + ". Il faut au minimum une colonne de date et une colonne de montant.");
        }
        int iContrepartie = trouver(colonnes, CONTREPARTIES);
        int iIban = trouver(colonnes, IBANS);
        int iCommunication = trouver(colonnes, COMMUNICATIONS);
        int iStructuree = trouver(colonnes, STRUCTUREES);

        List<MouvementBancaire> mouvements = new ArrayList<>();
        for (int n = 1; n < lignes.size(); n++) {
            List<String> cellules = decouper(lignes.get(n), separateur);

            LocalDate date = date(cellule(cellules, iDate));
            Long centimes = centimes(cellule(cellules, iMontant));
            // Une ligne sans date ni montant exploitables est ignoree plutot
            // que fatale : les exports se terminent souvent par une ligne de
            // total ou une ligne vide, et refuser tout le fichier pour cela
            // serait absurde.
            if (date == null || centimes == null) {
                continue;
            }

            mouvements.add(new MouvementBancaire(
                    date,
                    centimes,
                    borne(cellule(cellules, iContrepartie), 140),
                    iban(cellule(cellules, iIban)),
                    borne(cellule(cellules, iCommunication), 300),
                    structuree(cellule(cellules, iStructuree), cellule(cellules, iCommunication))));
        }

        if (mouvements.isEmpty()) {
            throw new CsvException("Aucune ligne exploitable. Colonnes lues : " + String.join(" | ", entetes));
        }
        return mouvements;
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
        // Egalite d'abord : « date » ne doit pas gagner sur « date valeur »
        // quand les deux existent.
        for (String synonyme : synonymes) {
            Integer index = colonnes.get(synonyme);
            if (index != null) {
                return index;
            }
        }
        for (String synonyme : synonymes) {
            for (Map.Entry<String, Integer> colonne : colonnes.entrySet()) {
                if (colonne.getKey().contains(synonyme)) {
                    return colonne.getValue();
                }
            }
        }
        return -1;
    }

    private LocalDate date(String valeur) {
        if (valeur == null) {
            return null;
        }
        String propre = valeur.trim();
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
