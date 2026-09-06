package fr.clubsportif.presences.domain;

import java.time.DayOfWeek;
import java.util.EnumSet;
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
 * <h2>La regle du club, et a qui elle s'applique</h2>
 * Un <strong>eleve</strong> vient soit le dimanche, soit en semaine — mardi,
 * samedi, ou les deux. Jamais les deux cotes a la fois. La regle est verifiee
 * ici, {@link #isValidForStudent}, plutot que dans un formulaire : elle
 * appartient au metier, et un futur ecran ne doit pas pouvoir l'oublier.
 *
 * <p>Elle ne s'applique <strong>ni aux moniteurs ni aux groupes</strong>, et
 * c'est un choix, pas un oubli. Un moniteur peut encadrer les trois jours : il
 * suit les cours, il ne les prend pas. Un groupe peut de meme tenir un cours le
 * dimanche et un autre le samedi, avec des eleves differents de chaque cote.
 */
public final class TrainingDays {

    /** Les seuls jours ouverts. Ailleurs, il n'y a pas de cours. */
    public static final List<DayOfWeek> ALLOWED =
            List.of(DayOfWeek.SUNDAY, DayOfWeek.TUESDAY, DayOfWeek.SATURDAY);

    /** Les jours « en semaine », par opposition au dimanche. */
    public static final Set<DayOfWeek> WEEKDAYS =
            EnumSet.of(DayOfWeek.TUESDAY, DayOfWeek.SATURDAY);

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

    /** Dimanche, mardi, samedi — l'ordre de la semaine du club, pas celui d'ISO. */
    public static Set<DayOfWeek> ordonner(Set<DayOfWeek> jours) {
        Set<DayOfWeek> ordonnes = new LinkedHashSet<>();
        for (DayOfWeek jour : ALLOWED) {
            if (jours.contains(jour)) {
                ordonnes.add(jour);
            }
        }
        return ordonnes;
    }

    /**
     * Un eleve vient le dimanche, ou en semaine, jamais les deux. Un ensemble
     * vide est refuse : un eleve sans jour n'apparaitrait sur aucune feuille, et
     * personne ne s'en apercevrait.
     *
     * <p>Aucun equivalent pour les moniteurs : ils peuvent encadrer les trois
     * jours. Si cette methode se met un jour a leur etre appliquee, ce sera une
     * decision, pas une extension naturelle.</p>
     */
    public static boolean isValidForStudent(Set<DayOfWeek> jours) {
        if (jours == null || jours.isEmpty()) {
            return false;
        }
        boolean dimanche = jours.contains(DayOfWeek.SUNDAY);
        boolean semaine = jours.stream().anyMatch(WEEKDAYS::contains);
        return dimanche != semaine;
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
            case SUNDAY -> "dimanche";
            case TUESDAY -> "mardi";
            case SATURDAY -> "samedi";
            default -> jour.name().toLowerCase();
        };
    }
}
