package fr.clubsportif.presences.domain;

import java.time.LocalDate;
import java.time.Month;
import java.util.ArrayList;
import java.util.List;

/**
 * La saison sportive : de septembre a aout.
 *
 * <h2>Pourquoi pas l'annee civile</h2>
 * Le club vit en saisons. On s'inscrit en septembre, on paie sa cotisation pour
 * l'annee qui commence, et le mois de janvier ne signifie rien pour un membre.
 * Compter les cotisations en annee civile couperait chaque saison en deux au 31
 * decembre, et la question « qui n'a pas paye ? » n'aurait plus de reponse
 * lisible entre janvier et aout.
 *
 * <h2>Ce que cela ne change pas</h2>
 * Le livre comptable reste en <strong>annee civile</strong> : c'est l'exercice
 * que le greffe attend, et il n'est pas negociable. Une cotisation encaissee en
 * septembre 2025 est donc une recette de l'exercice 2025 <em>et</em> une
 * cotisation de la saison 2025-2026. Les deux notions cohabitent parce que le
 * club et le greffe ne comptent pas la meme chose ; les melanger reviendrait a
 * fausser l'un pour arranger l'autre.
 *
 * <p>Une saison est designee par son annee de depart : 2025 vaut 2025-2026.</p>
 */
public final class Season {

    /** Le mois ou la saison bascule. Septembre : la rentree, pas le calendrier. */
    public static final Month DEBUT = Month.SEPTEMBER;

    private Season() {
    }

    /** La saison a laquelle appartient cette date. */
    public static int of(LocalDate date) {
        return date.getMonthValue() >= DEBUT.getValue() ? date.getYear() : date.getYear() - 1;
    }

    /** La saison en cours aujourd'hui. */
    public static int courante() {
        return of(LocalDate.now());
    }

    /** « 2025-2026 ». */
    public static String label(int saison) {
        return saison + "-" + (saison + 1);
    }

    public static LocalDate debut(int saison) {
        return LocalDate.of(saison, DEBUT, 1);
    }

    public static LocalDate fin(int saison) {
        return debut(saison + 1).minusDays(1);
    }

    /**
     * Les saisons proposables : la courante et les cinq precedentes.
     *
     * <p>Pas de saison future : proposer 2027-2028 en 2026 invite a saisir des
     * cotisations pour une saison qui n'a pas d'inscrits, et ces lignes-la ne se
     * retrouvent plus.</p>
     */
    public static List<Integer> recentes() {
        List<Integer> saisons = new ArrayList<>();
        int courante = courante();
        for (int s = courante; s >= courante - 5; s--) {
            saisons.add(s);
        }
        return saisons;
    }

    /** Tolerante : une valeur hors des bornes plausibles vaut la saison en cours. */
    public static int parse(Integer saison) {
        int courante = courante();
        if (saison == null || saison < courante - 20 || saison > courante + 1) {
            return courante;
        }
        return saison;
    }
}
