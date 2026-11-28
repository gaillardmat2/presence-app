package fr.clubsportif.presences.domain;

import java.time.DayOfWeek;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Les jours d'entrainement, portes par un groupe, un eleve ou l'appartenance
 * d'un moniteur a un club.
 *
 * <h2>Pourquoi une chaine et non une table</h2>
 * L'ensemble est stocke en clair, « SUNDAY,SATURDAY », dans une colonne de
 * texte. Une table de liaison serait plus canonique, mais elle ajouterait trois
 * jointures a chaque lecture pour representer au plus trois valeurs prises dans
 * un ensemble ferme. La chaine se lit dans un export, se compare a l'oeil dans
 * une sauvegarde, et se restaure sans ceremonie.
 *
 <h2>La restriction appartient au club, plus au code</h2>
 * La regle etait ecrite ici : dimanche d'un cote, mardi et samedi de l'autre.
 * Elle interdisait le jeudi a qui en avait besoin, et il fallait recompiler pour
 * en changer. Chaque club definit desormais ses jours et deux
 * <strong>groupes de jours nommes</strong> ; un eleve appartient a un seul
 * groupe. Voir {@code Club.acceptsForStudent}.
 *
 * <p>Elle ne s'applique <strong>ni aux moniteurs ni aux groupes</strong>, et
 * c'est un choix, pas un oubli. Un moniteur encadre les jours qu'il veut : il
 * suit les cours, il ne les prend pas. Un groupe peut de meme tenir un cours le
 * dimanche et un autre le samedi, avec des eleves differents de chaque cote.
 */
public final class TrainingDays {

    /**
     * Les jours de la semaine, du lundi au dimanche. Tous sont ouverts : c'est
     * au club de dire lesquels il utilise. Restreindre ici avait deja coute une
     * demande — le jeudi — et l'ouverture ne coute rien, un club n'affichant que
     * ses propres jours.
     */
    public static final List<DayOfWeek> ALLOWED = List.of(
            DayOfWeek.MONDAY, DayOfWeek.TUESDAY, DayOfWeek.WEDNESDAY, DayOfWeek.THURSDAY,
            DayOfWeek.FRIDAY, DayOfWeek.SATURDAY, DayOfWeek.SUNDAY);

    public static final String DEFAULT = DayOfWeek.SUNDAY.name();

    private TrainingDays() {
    }

    /**
     * Lit la chaine stockee. Tolerante : une valeur inconnue est ignoree plutot
     * que de faire echouer le chargement d'une fiche.
     */
    public static Set<DayOfWeek> parse(String stored) {
        Set<DayOfWeek> jours = new LinkedHashSet<>();
        if (stored == null || stored.isBlank()) {
            return jours;
        }
        for (String morceau : stored.split(",")) {
            String nom = morceau.trim().toUpperCase();
            for (DayOfWeek jour : ALLOWED) {
                if (jour.name().equals(nom)) {
                    jours.add(jour);
                }
            }
        }
        return ordonner(jours);
    }

    /** Ecrit la chaine, toujours dans le meme ordre : deux fiches se comparent. */
    public static String format(Set<DayOfWeek> jours) {
        StringBuilder texte = new StringBuilder();
        for (DayOfWeek jour : ordonner(jours)) {
            if (texte.length() > 0) {
                texte.append(',');
            }
            texte.append(jour.name());
        }
        return texte.toString();
    }

    /**
     * Les cases cochees d'un formulaire en jours.
     *
     * <p>Un groupe de cases a cocher renvoie des noms : « MONDAY », « SATURDAY ».
     * Cette methode les transforme en jours, et ignore tout nom inconnu plutot
     * que de faire echouer l'enregistrement. Utilisee par toutes les fiches qui
     * proposent des jours : club, groupe, moniteur, eleve.</p>
     */
    public static Set<DayOfWeek> depuisCases(List<String> noms) {
        Set<DayOfWeek> jours = new LinkedHashSet<>();
        if (noms == null) {
            return jours;
        }
        for (String nom : noms) {
            for (DayOfWeek jour : ALLOWED) {
                if (jour.name().equals(nom)) {
                    jours.add(jour);
                }
            }
        }
        return jours;
    }

    /**
     * L'inverse de {@link #depuisCases} : les jours en noms de cases, pour
     * pre-cocher un formulaire qu'on rouvre.
     */
    public static List<String> enCases(Collection<DayOfWeek> jours) {
        List<String> noms = new ArrayList<>();
        if (jours == null) {
            return noms;
        }
        for (DayOfWeek jour : jours) {
            noms.add(jour.name());
        }
        return noms;
    }

    /** Toujours du lundi au dimanche : deux fiches se comparent a l'oeil. */
    public static Set<DayOfWeek> ordonner(Set<DayOfWeek> jours) {
        Set<DayOfWeek> ordonnes = new LinkedHashSet<>();
        for (DayOfWeek jour : ALLOWED) {
            if (jours.contains(jour)) {
                ordonnes.add(jour);
            }
        }
        return ordonnes;
    }

    /** Tous les jours de {@code sous} figurent-ils dans {@code ensemble} ? */
    public static boolean contient(Set<DayOfWeek> ensemble, Set<DayOfWeek> sous) {
        return ensemble != null && sous != null && !sous.isEmpty() && ensemble.containsAll(sous);
    }

    /** « dimanche », « mardi et samedi » — pour l'affichage. */
    public static String label(Set<DayOfWeek> jours) {
        Set<DayOfWeek> ordonnes = ordonner(jours);
        if (ordonnes.isEmpty()) {
            return "aucun jour";
        }
        List<String> noms = ordonnes.stream().map(TrainingDays::label).toList();
        if (noms.size() == 1) {
            return noms.get(0);
        }
        return String.join(", ", noms.subList(0, noms.size() - 1))
                + " et " + noms.get(noms.size() - 1);
    }

    public static String label(DayOfWeek jour) {
        return switch (jour) {
            case MONDAY -> "lundi";
            case TUESDAY -> "mardi";
            case WEDNESDAY -> "mercredi";
            case THURSDAY -> "jeudi";
            case FRIDAY -> "vendredi";
            case SATURDAY -> "samedi";
            case SUNDAY -> "dimanche";
        };
    }
}
