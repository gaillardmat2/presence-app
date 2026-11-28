package fr.clubsportif.presences.domain;

import jakarta.persistence.*;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * Un stage ou un evenement ponctuel : une seance hors calendrier.
 *
 * <p>Il appartient au club et non a un groupe, parce qu'il en reunit justement
 * plusieurs — et parfois des gens de l'exterieur. Sa feuille n'est donc pas un
 * appel de groupe : c'est une liste de participants, batie a la main ou reprise
 * d'un groupe entier.</p>
 */
@Entity
@Table(name = "club_event")
public class ClubEvent {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "club_id", nullable = false)
    private Club club;

    @Column(nullable = false, length = 160)
    private String title;

    @Column(name = "event_date", nullable = false)
    private LocalDate eventDate;

    @Column(length = 160)
    private String place;

    @Column(length = 1000)
    private String notes;

    /** Le prix demande par participant, en centimes. Zero : stage gratuit. */
    @Column(name = "fee_cents", nullable = false)
    private long feeCents;

    /** La recette du livre, une fois le stage reporte. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "cash_entry_id")
    private CashEntry cashEntry;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "created_by_id")
    private Monitor createdBy;

    @OneToMany(mappedBy = "event", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("id asc")
    private List<ClubEventParticipant> participants = new ArrayList<>();

    public boolean isPayant() {
        return feeCents > 0;
    }

    public boolean isReporte() {
        return cashEntry != null;
    }

    public String getFeeLabel() {
        return Montants.format(feeCents);
    }

    public boolean isPasse() {
        return eventDate != null && eventDate.isBefore(LocalDate.now());
    }

    // ----------------------------------------------------------- accesseurs

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public Club getClub() {
        return club;
    }

    public void setClub(Club club) {
        this.club = club;
    }

    public String getTitle() {
        return title;
    }

    public void setTitle(String title) {
        this.title = title;
    }

    public LocalDate getEventDate() {
        return eventDate;
    }

    public void setEventDate(LocalDate eventDate) {
        this.eventDate = eventDate;
    }

    public String getPlace() {
        return place;
    }

    public void setPlace(String place) {
        this.place = place;
    }

    public String getNotes() {
        return notes;
    }

    public void setNotes(String notes) {
        this.notes = notes;
    }

    public long getFeeCents() {
        return feeCents;
    }

    public void setFeeCents(long feeCents) {
        this.feeCents = feeCents;
    }

    public CashEntry getCashEntry() {
        return cashEntry;
    }

    public void setCashEntry(CashEntry cashEntry) {
        this.cashEntry = cashEntry;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }

    public Monitor getCreatedBy() {
        return createdBy;
    }

    public void setCreatedBy(Monitor createdBy) {
        this.createdBy = createdBy;
    }

    public List<ClubEventParticipant> getParticipants() {
        return participants;
    }

    public void setParticipants(List<ClubEventParticipant> participants) {
        this.participants = participants;
    }
}
