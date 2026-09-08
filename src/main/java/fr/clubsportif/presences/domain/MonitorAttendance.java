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

    /**
     * Temps preste aupres du groupe, en minutes. Nul tant que rien n'a ete
     * encode : l'absence d'information n'est pas un temps nul, qui voudrait
     * dire « venu pour rien ».
     */
    @Column(name = "minutes")
    private Integer minutes;

    /**
     * Qui a corrige le temps depuis l'administration, et quand.
     *
     * <p>Vides pour un temps encode normalement sur la feuille d'appel : il n'y
     * a alors rien a expliquer, {@link #recordedBy} dit deja qui a pris
     * l'appel. Remplis, ils repondent a la seule question qui se pose sur une
     * paie : pourquoi ce chiffre-la.</p>
     */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "minutes_corrected_by_id")
    private Monitor minutesCorrectedBy;

    @Column(name = "minutes_corrected_at")
    private Instant minutesCorrectedAt;

    @Transient
    public boolean isDureeCorrigee() {
        return minutesCorrectedAt != null;
    }

    /** La duree telle qu'on la retape dans un champ : « 1h30 ». */
    @Transient
    public String getDurationInput() {
        return Durees.saisie(minutes);
    }

    /** « 1 h 30 », pour l'affichage. Vide si rien n'est encode. */
    public String getDurationLabel() {
        return Durees.label(minutes);
    }
}
