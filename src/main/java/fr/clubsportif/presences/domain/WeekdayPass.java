package fr.clubsportif.presences.domain;

import jakarta.persistence.*;

import java.time.Instant;
import java.time.LocalDate;

/**
 * Un laissez-passer : encadrer une seance d'un jour reserve aux ceintures
 * noires, une fois, a une date precise.
 *
 * <h2>Pourquoi une ligne datee plutot qu'une case</h2>
 * Une derogation permanente disait « cette personne encadre le mardi ». La
 * regle du club dit autre chose : elle encadre <em>ce</em> mardi-la, parce
 * qu'on manquait quelqu'un. Une case ne peut pas porter une date, et sans date
 * il est impossible de dire, deux mois plus tard, quelles seances elle avait le
 * droit de voir.
 *
 * <h2>Ce qu'il ouvre</h2>
 * La feuille d'appel de cette seance, et elle seule. Les autres seances du meme
 * jour restent fermees, avant comme apres — c'est la moitie de la regle qui
 * porte sur la lecture, et c'est celle qu'une case aurait laissee de cote.
 *
 * <h2>Un refus se conserve</h2>
 * Une demande refusee n'est pas effacee. Savoir qu'on a dit non, et pourquoi,
 * vaut mieux que de laisser croire que la demande n'a jamais existe — et evite
 * qu'elle revienne trois fois.
 */
@Entity
@Table(name = "weekday_pass",
        uniqueConstraints = @UniqueConstraint(
                name = "uk_weekday_pass",
                columnNames = {"monitor_id", "group_id", "session_date"}))
public class WeekdayPass {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "monitor_id", nullable = false)
    private Monitor monitor;

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "group_id", nullable = false)
    private TrainingGroup group;

    @Column(name = "session_date", nullable = false)
    private LocalDate sessionDate;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private PassStatus status = PassStatus.DEMANDE;

    /** Le motif donne par le demandeur. */
    @Column(length = 300)
    private String reason;

    @Column(name = "requested_at", nullable = false)
    private Instant requestedAt = Instant.now();

    @Column(name = "decided_at")
    private Instant decidedAt;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "decided_by_id")
    private Monitor decidedBy;

    /** Ce que l'administrateur a repondu, accord comme refus. */
    @Column(name = "decision_note", length = 300)
    private String decisionNote;

    public boolean isGranted() {
        return status == PassStatus.ACCORDE;
    }

    public boolean isPending() {
        return status == PassStatus.DEMANDE;
    }

    // ----------------------------------------------------------- accesseurs

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public Monitor getMonitor() {
        return monitor;
    }

    public void setMonitor(Monitor monitor) {
        this.monitor = monitor;
    }

    public TrainingGroup getGroup() {
        return group;
    }

    public void setGroup(TrainingGroup group) {
        this.group = group;
    }

    public LocalDate getSessionDate() {
        return sessionDate;
    }

    public void setSessionDate(LocalDate sessionDate) {
        this.sessionDate = sessionDate;
    }

    public PassStatus getStatus() {
        return status;
    }

    public void setStatus(PassStatus status) {
        this.status = status;
    }

    public String getReason() {
        return reason;
    }

    public void setReason(String reason) {
        this.reason = reason;
    }

    public Instant getRequestedAt() {
        return requestedAt;
    }

    public void setRequestedAt(Instant requestedAt) {
        this.requestedAt = requestedAt;
    }

    public Instant getDecidedAt() {
        return decidedAt;
    }

    public void setDecidedAt(Instant decidedAt) {
        this.decidedAt = decidedAt;
    }

    public Monitor getDecidedBy() {
        return decidedBy;
    }

    public void setDecidedBy(Monitor decidedBy) {
        this.decidedBy = decidedBy;
    }

    public String getDecisionNote() {
        return decisionNote;
    }

    public void setDecisionNote(String decisionNote) {
        this.decisionNote = decisionNote;
    }
}
