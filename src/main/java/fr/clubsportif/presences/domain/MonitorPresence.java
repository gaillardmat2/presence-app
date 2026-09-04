package fr.clubsportif.presences.domain;

/** Presence declaree ou constatee d'un moniteur sur une seance. */
public enum MonitorPresence {

    PRESENT("Present"),
    ABSENT("Absent"),
    UNKNOWN("Non renseigne");

    private final String label;

    MonitorPresence(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }
}
