package fr.clubsportif.presences.domain;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Les mutualites belges, telles qu'elles apparaissent dans un libelle de
 * virement.
 *
 * <h2>A quoi elles servent ici</h2>
 * Beaucoup de cotisations arrivent avec, dans la communication, le nom du membre
 * <em>et</em> celui d'une mutuelle — l'intervention « sport » que la mutualite
 * rembourse. Reconnaitre ce nom est un second signal, independant du nom du
 * membre : il distingue une cotisation d'un remboursement quelconque a quelqu'un
 * qui porte le meme patronyme.
 *
 * <h2>Ce qui n'est jamais fait</h2>
 * Aucune mutuelle n'est rattachee a une personne, ni stockee sur sa fiche.
 * L'affiliation a une mutualite est une donnee de sante ; elle n'a rien a faire
 * dans un logiciel de club. Le nom sert a lire une ligne de banque, le temps de
 * la lire, et rien de plus. Ce qui est conserve, c'est le libelle du virement
 * tel que la banque l'a ecrit — la piece comptable, que le club garde de toute
 * facon.
 *
 * <h2>La liste</h2>
 * Les grandes unions nationales et les mutualites qu'on rencontre couramment sur
 * un extrait belge. Elle n'a pas vocation a etre exhaustive : chaque club peut
 * ajouter les siennes sur sa fiche, une par ligne. Une liste figee aurait
 * demande un deploiement pour chaque nom manquant.
 */
public final class Mutuelles {

    private static final List<String> CONNUES = List.of(
            // Unions nationales et leurs appellations courantes
            "SOLIDARIS",
            "MUTUALITE SOCIALISTE",
            "MUTUALITE CHRETIENNE",
            "CHRISTELIJKE MUTUALITEIT",
            "CM",
            "MC",
            "PARTENAMUT",
            "HELAN",
            "MUTUALITE NEUTRE",
            "NEUTRAAL ZIEKENFONDS",
            "MUTUALIA",
            "MUTPLUS",
            "MUT PLUS",
            "EUROMUT",
            "OMNIMUT",
            "SECUREX",
            "LIBERALE MUTUALITEIT",
            "MUTUALITE LIBERALE",
            "MLOZ",
            "MUTUALITES LIBRES",
            "ONAFHANKELIJKE ZIEKENFONDSEN",
            "CAAMI",
            "HZIV",
            "FREIE KRANKENKASSE",
            // Le mot lui-meme : « MUTUELLE X », « MUTUALITE Y »
            "MUTUELLE",
            "MUTUALITE",
            "ZIEKENFONDS");

    private Mutuelles() {
    }

    /**
     * La liste a chercher pour ce club : celles que l'application connait, plus
     * celles que le club a ajoutees.
     */
    public static List<String> pour(String supplementaires) {
        Set<String> toutes = new LinkedHashSet<>();
        for (String nom : CONNUES) {
            toutes.add(nom);
        }
        for (String nom : lignes(supplementaires)) {
            String propre = normalise(nom);
            if (propre.length() >= 3) {
                toutes.add(propre);
            }
        }
        return new ArrayList<>(toutes);
    }

    /** Celles fournies d'origine, pour les afficher a cote du champ de saisie. */
    public static List<String> connues() {
        return CONNUES;
    }

    /**
     * Le nom de mutuelle trouve dans ce texte, ou null.
     *
     * <p>Le texte est attendu deja normalise (majuscules, sans accents). La
     * comparaison exige des <strong>limites de mot</strong> : sans elles, « CM »
     * se reconnaitrait au milieu de n'importe quelle reference structuree.</p>
     */
    public static String dans(String texteNormalise, List<String> aChercher) {
        if (texteNormalise == null || texteNormalise.isBlank()) {
            return null;
        }
        String avecBords = " " + texteNormalise + " ";
        String trouve = null;
        for (String nom : aChercher) {
            if (avecBords.contains(" " + nom + " ")
                    // Le plus long gagne : « MUTUALITE CHRETIENNE » plutot que
                    // « MUTUALITE », qui est dedans.
                    && (trouve == null || nom.length() > trouve.length())) {
                trouve = nom;
            }
        }
        return trouve;
    }

    /** Majuscules, sans accents, ponctuation reduite a des espaces. */
    public static String normalise(String texte) {
        if (texte == null) {
            return "";
        }
        String sansAccent = Normalizer.normalize(texte, Normalizer.Form.NFD)
                .replaceAll("\\p{M}+", "");
        return sansAccent.toUpperCase()
                .replaceAll("[^A-Z0-9]+", " ")
                .trim();
    }

    /** Les lignes non vides d'un texte saisi, sans les blancs de bord. */
    public static List<String> lignes(String texte) {
        List<String> resultat = new ArrayList<>();
        if (texte == null) {
            return resultat;
        }
        for (String ligne : texte.split("\\R")) {
            String propre = ligne.trim();
            if (!propre.isEmpty()) {
                resultat.add(propre);
            }
        }
        return resultat;
    }
}
