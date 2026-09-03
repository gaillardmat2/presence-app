package fr.clubsportif.presences.domain;

/** Statut de presence d'un eleve sur une seance. */
public enum AttendanceStatus {

    PRESENT("Present", true),
    LATE("Retard", true),
    EXCUSED("Absence excusee", false),
    ABSENT("Absent", false);

    private final String label;
    private final boolean countsAsPresent;

    AttendanceStatus(String label, boolean countsAsPresent) {
        this.label = label;
        this.countsAsPresent = countsAsPresent;
    }

    public String getLabel() {
        return label;
    }

    /**
     * Un retard compte comme une presence dans les statistiques et dans le calcul
     * des absences repetees. Une absence excusee compte comme une absence.
     */
    public boolean isCountsAsPresent() {
        return countsAsPresent;
    }
}
