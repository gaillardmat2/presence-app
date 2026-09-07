package fr.clubsportif.presences.domain;

/**
 * Ou l'argent est passe. L'etat du patrimoine distingue les valeurs
 * disponibles ; sans cette information, il faudrait la retrouver ligne par
 * ligne au moment de l'etablir.
 */
public enum PaymentMethod {

    BANQUE("Banque"),
    CAISSE("Caisse");

    private final String label;

    PaymentMethod(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }
}
