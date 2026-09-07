package fr.clubsportif.presences.domain;

/** Ou en est une demande de laissez-passer. */
public enum PassStatus {

    DEMANDE("En attente"),
    ACCORDE("Accordé"),
    REFUSE("Refusé");

    private final String label;

    PassStatus(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }
}
