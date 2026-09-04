package fr.clubsportif.presences.domain;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.time.Instant;

/**
 * Presence d'un moniteur sur une seance. Peut etre saisie a l'avance par le
 * moniteur lui-meme (declaration de disponibilite) ou le jour meme par le
 * moniteur qui fait l'appel.
 */
@Entity
@Table(
        name = "monitor_attendance",
        uniqueConstraints = @UniqueConstraint(name = "uk_monitor_attendance", columnNames = {"session_id", "monitor_id"})
)
@Getter
@Setter
public class MonitorAttendance {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "session_id", nullable = false)
    private TrainingSession session;

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "monitor_id", nullable = false)
    private Monitor monitor;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private MonitorPresence status = MonitorPresence.UNKNOWN;

    @Column(length = 300)
    private String reason;

    /** Saisi avant la seance par le moniteur lui-meme. */
    @Column(name = "declared_in_advance", nullable = false)
    private boolean declaredInAdvance = false;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "recorded_by_id")
    private Monitor recordedBy;

    @Column(name = "recorded_at", nullable = false)
    private Instant recordedAt = Instant.now();
}
