package fr.clubsportif.presences.domain;

import jakarta.persistence.*;

/**
 * Lien d'inscription envoye depuis l'administration. C'est le seul moyen de
 * creer un compte : il n'y a pas d'inscription libre.
 */
@Entity
@Table(name = "invitation_token", uniqueConstraints = @UniqueConstraint(name = "uk_invitation_token", columnNames = "token"))
public class InvitationToken extends JetonAUsageUnique {

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "created_by_id")
    private Monitor createdBy;

    // ----------------------------------------------------------- accesseurs

    public Monitor getCreatedBy() {
        return createdBy;
    }

    public void setCreatedBy(Monitor createdBy) {
        this.createdBy = createdBy;
    }

}
