package fr.clubsportif.presences.domain;

/** Nature d'une alerte remontee au moniteur responsable du groupe. */
public enum AlertType {

    /** Un eleve a enchaine le nombre d'absences defini par le parametrage. */
    STUDENT_REPEATED_ABSENCE("Absences repetees d'un eleve"),

    /** Un eleve a declenche une alerte mais ses coordonnees sont incompletes. */
    STUDENT_CONTACT_INCOMPLETE("Coordonnees d'eleve a completer"),

    /** Un moniteur du groupe a declare son absence pour une seance a venir. */
    MONITOR_ABSENCE("Absence d'un moniteur");

    private final String label;

    AlertType(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }
}
