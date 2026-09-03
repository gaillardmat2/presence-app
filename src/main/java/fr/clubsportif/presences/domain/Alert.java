package fr.clubsportif.presences.domain;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.time.Instant;
import java.time.LocalDate;

/**
 * Alerte destinee a un moniteur (en general le responsable du groupe).
 * Elle alimente la cloche de notifications et la pop-up affichee a la connexion.
 */
@Entity
@Table(name = "alert")
@Getter
@Setter
public class Alert {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "club_id", nullable = false)
    private Club club;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 40)
    private AlertType type;

    /** Moniteur destinataire de la pop-up et de la cloche. */
    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "target_monitor_id", nullable = false)
    private Monitor targetMonitor;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "group_id")
    private TrainingGroup group;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "student_id")
    private Student student;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "monitor_id")
    private Monitor monitor;

    @Column(nullable = false, length = 400)
    private String message;

    /** Nombre d'absences consecutives ayant declenche l'alerte, le cas echeant. */
    @Column(name = "absence_count")
    private Integer absenceCount;

    /** Date de la seance ayant declenche l'alerte. */
    @Column(name = "trigger_date")
    private LocalDate triggerDate;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    /** La pop-up a ete affichee et fermee par le destinataire. */
    @Column(name = "popup_dismissed_at")
    private Instant popupDismissedAt;

    @Column(name = "read_at")
    private Instant readAt;

    /** Le moniteur a declare avoir contacte la famille. */
    @Column(name = "resolved_at")
    private Instant resolvedAt;

    @Column(name = "email_sent_at")
    private Instant emailSentAt;

    public boolean isRead() {
        return readAt != null;
    }

    public boolean isResolved() {
        return resolvedAt != null;
    }

    public boolean isPopupPending() {
        return popupDismissedAt == null && resolvedAt == null;
    }
}
