package fr.clubsportif.presences.domain;

/**
 * Roles applicatifs. Seuls les moniteurs se connectent a l'application.
 *
 * MONITOR     : acces limite a son propre groupe.
 * CLUB_ADMIN  : acces a l'interface d'administration de son club.
 * SYSADMIN    : acces a tous les clubs et aux parametres systeme.
 */
public enum Role {

    MONITOR("Moniteur"),
    CLUB_ADMIN("Administrateur du club"),
    SYSADMIN("Administrateur systeme");

    private final String label;

    Role(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }

    /** Peut ouvrir l'interface d'administration. */
    public boolean isAdmin() {
        return this == CLUB_ADMIN || this == SYSADMIN;
    }

    /** Nom de l'autorite Spring Security correspondante. */
    public String authority() {
        return "ROLE_" + name();
    }
}
