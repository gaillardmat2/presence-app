package fr.clubsportif.presences.domain;

/** Etat d'une seance du dimanche. */
public enum SessionStatus {

    PLANNED("Prevue"),
    IN_PROGRESS("Appel en cours"),
    VALIDATED("Appel valide"),
    CANCELLED("Seance annulee");

    private final String label;

    SessionStatus(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }
}
