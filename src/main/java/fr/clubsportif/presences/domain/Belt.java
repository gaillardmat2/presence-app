package fr.clubsportif.presences.domain;

import java.util.ArrayList;
import java.util.List;

/**
 * Les grades, dans l'ordre de progression, et par cursus.
 *
 * <h2>Pourquoi les noms sont prefixes</h2>
 * « Ceinture blanche » existe des deux cotes, et ne designe pas la meme chose :
 * chez les enfants elle ouvre une progression a barrettes, chez les adultes elle
 * ouvre celle qui mene au noir. Deux constantes distinctes, donc, et un libelle
 * identique a l'ecran — c'est la categorie qui leve l'ambiguite, et elle est
 * toujours affichee a cote.
 *
 * <h2>L'ordre</h2>
 * Le rang sert a afficher la progression dans le bon sens et, plus tard, a
 * repondre a « cette personne a-t-elle le grade requis ». Il ne se compare
 * qu'a l'interieur d'un meme cursus : une jaune enfant et une orange adulte ne
 * se classent pas l'une par rapport a l'autre.
 */
public enum Belt {

    ENFANT_BLANCHE(BeltCategory.ENFANT, "Ceinture blanche", 1),
    ENFANT_BLANCHE_1_JAUNE(BeltCategory.ENFANT, "Ceinture blanche, 1 barrette jaune", 2),
    ENFANT_BLANCHE_2_JAUNE(BeltCategory.ENFANT, "Ceinture blanche, 2 barrettes jaunes", 3),
    ENFANT_BLANCHE_JAUNE(BeltCategory.ENFANT, "Ceinture blanche-jaune", 4),
    ENFANT_JAUNE(BeltCategory.ENFANT, "Ceinture jaune", 5),
    ENFANT_JAUNE_1_ORANGE(BeltCategory.ENFANT, "Ceinture jaune, 1 barrette orange", 6),
    ENFANT_JAUNE_2_ORANGE(BeltCategory.ENFANT, "Ceinture jaune, 2 barrettes oranges", 7),

    ADULTE_BLANCHE(BeltCategory.ADULTE, "Ceinture blanche", 1),
    ADULTE_ORANGE(BeltCategory.ADULTE, "Ceinture orange", 2),
    ADULTE_VERTE(BeltCategory.ADULTE, "Ceinture verte", 3),
    ADULTE_BLEUE(BeltCategory.ADULTE, "Ceinture bleue", 4),
    ADULTE_MARRON(BeltCategory.ADULTE, "Ceinture marron", 5),
    ADULTE_NOIRE(BeltCategory.ADULTE, "Ceinture noire", 6);

    private final BeltCategory category;
    private final String label;
    private final int rank;

    Belt(BeltCategory category, String label, int rank) {
        this.category = category;
        this.label = label;
        this.rank = rank;
    }

    public BeltCategory getCategory() {
        return category;
    }

    public String getLabel() {
        return label;
    }

    public int getRank() {
        return rank;
    }

    /** « Ceinture jaune (Enfant) » — pour un historique, ou une liste melangee. */
    public String getFullLabel() {
        return label + " (" + category.getLabel() + ")";
    }

    /** La ceinture noire : le grade qui ouvrira l'encadrement en semaine. */
    public boolean isNoire() {
        return this == ADULTE_NOIRE;
    }

    /** Les grades d'un cursus, dans l'ordre. */
    public static List<Belt> of(BeltCategory category) {
        List<Belt> grades = new ArrayList<>();
        for (Belt belt : values()) {
            if (belt.category == category) {
                grades.add(belt);
            }
        }
        return grades;
    }

    /** Tolerante : une valeur inconnue vaut « aucun grade » plutot qu'une erreur. */
    public static Belt parse(String nom) {
        if (nom == null || nom.isBlank()) {
            return null;
        }
        for (Belt belt : values()) {
            if (belt.name().equals(nom.trim())) {
                return belt;
            }
        }
        return null;
    }
}
