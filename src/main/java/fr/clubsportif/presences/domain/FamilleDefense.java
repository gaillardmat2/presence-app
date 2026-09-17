package fr.clubsportif.presences.domain;

import java.util.List;

/**
 * La famille d'une defense : cle, projection, frappe...
 *
 * <h2>A quoi elle sert, puisqu'on a deja le nom de la defense</h2>
 * A equilibrer. Un cours de quatre defenses dont quatre projections n'est pas
 * le meme cours que deux cles et deux projections, et c'est exactement le
 * genre de chose qu'un moniteur ecrit dans son retour : « trop de projections
 * pour les blanches ». Sans famille, cette remarque ne peut etre appliquee par
 * personne — ni par la generation, ni par l'assistant. Avec elle, elle devient
 * une contrainte qu'on sait tenir.
 *
 * <h2>Pourquoi une enumeration, et non une table</h2>
 * Contrairement aux attaques et aux cles finales, ces familles ne sont pas le
 * vocabulaire d'un club : ce sont les grandes categories du travail, les memes
 * partout. Les rendre modifiables par club ferait diverger ce qui doit rester
 * comparable, et {@code AUTRE} suffit a accueillir ce qui n'entre nulle part.
 */
public enum FamilleDefense {

    CLE("Clé"),
    PROJECTION("Projection"),
    IMMOBILISATION("Immobilisation"),
    FRAPPE("Frappe / atemi"),
    DEGAGEMENT("Dégagement"),
    AUTRE("Autre");

    private final String label;

    FamilleDefense(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }

    public static List<FamilleDefense> toutes() {
        return List.of(values());
    }

    /** Tolerante : une valeur inconnue vaut {@code AUTRE} plutot qu'une erreur. */
    public static FamilleDefense parse(String nom) {
        if (nom == null || nom.isBlank()) {
            return AUTRE;
        }
        for (FamilleDefense famille : values()) {
            if (famille.name().equalsIgnoreCase(nom.trim())) {
                return famille;
            }
        }
        return AUTRE;
    }
}
