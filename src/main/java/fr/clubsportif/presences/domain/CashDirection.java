package fr.clubsportif.presences.domain;

/** Le sens d'un mouvement. Le montant, lui, reste toujours positif. */
public enum CashDirection {

    RECETTE("Recette"),
    DEPENSE("Dépense");

    private final String label;

    CashDirection(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }
}
