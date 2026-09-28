package fr.clubsportif.presences.domain;

import java.util.List;

/**
 * Le rangement du depot du conseil d'administration.
 *
 * <h2>Pourquoi des categories fixes</h2>
 * Un depot de dossiers libres finit en « Divers », « Divers 2 » et « a trier ».
 * Cinq categories couvrent ce que produit une petite ASBL, et la barre de
 * recherche fait le reste — on cherche un PV par sa date ou son titre, pas en
 * ouvrant des dossiers.
 */
public enum BoardCategory {

    PV("PV de réunion"),
    STATUTS("Statuts et publications"),
    COMPTES("Budgets et comptes"),
    COURRIERS("Courriers"),
    DIVERS("Divers");

    private final String label;

    BoardCategory(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }

    public static List<BoardCategory> toutes() {
        return List.of(values());
    }

    /** La categorie demandee, ou DIVERS : un libelle inconnu ne perd pas le document. */
    public static BoardCategory parse(String valeur) {
        if (valeur == null || valeur.isBlank()) {
            return DIVERS;
        }
        for (BoardCategory categorie : values()) {
            if (categorie.name().equalsIgnoreCase(valeur.trim())) {
                return categorie;
            }
        }
        return DIVERS;
    }
}
