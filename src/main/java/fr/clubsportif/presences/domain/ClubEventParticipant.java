package fr.clubsportif.presences.domain;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.time.Instant;

/**
 * Un participant a un stage : un eleve du club, ou un nom libre.
 *
 * <p>Les deux ne se melangent pas dans une meme colonne : un eleve est une
 * fiche, avec son groupe et son historique ; un participant exterieur n'est
 * qu'un nom sur une liste, et il n'a pas a creer de fiche d'eleve que personne
 * ne tiendra a jour.</p>
 */
@Entity
@Table(name = "club_event_participant")
@Getter
@Setter
public class ClubEventParticipant {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "event_id", nullable = false)
    private ClubEvent event;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "student_id")
    private Student student;

    @Column(name = "external_name", length = 160)
    private String externalName;

    @Column(nullable = false)
    private boolean present = false;

    @Column(nullable = false)
    private boolean paid = false;

    /** Ce que ce participant doit. Nul : le tarif du stage. */
    @Column(name = "amount_cents")
    private Long amountCents;

    @Column(name = "registered_at", nullable = false)
    private Instant registeredAt = Instant.now();

    public String getNom() {
        return student != null ? student.getFullName() : externalName;
    }

    public boolean isExterieur() {
        return student == null;
    }

    public String getGroupe() {
        return student == null || student.getGroup() == null ? "" : student.getGroup().getName();
    }

    /** Le montant du, celui du participant s'il en porte un, celui du stage sinon. */
    public long duCents() {
        if (amountCents != null) {
            return amountCents;
        }
        return event == null ? 0 : event.getFeeCents();
    }

    public String getDuLabel() {
        return Montants.format(duCents());
    }
}
