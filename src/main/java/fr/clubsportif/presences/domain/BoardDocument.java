package fr.clubsportif.presences.domain;

import jakarta.persistence.*;

import java.time.LocalDate;

/** Un document du conseil d'administration : PV, statuts, budget, courrier. */
@Entity
@Table(name = "board_document")
public class BoardDocument extends FichierJoint {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "club_id", nullable = false)
    private Club club;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private BoardCategory category = BoardCategory.DIVERS;

    @Column(nullable = false, length = 200)
    private String title;

    /** La date du document lui-meme — celle du PV, pas celle du depot. */
    @Column(name = "doc_date")
    private LocalDate docDate;

    @Column(length = 500)
    private String notes;

    // ----------------------------------------------------------- accesseurs

    public Club getClub() {
        return club;
    }

    public void setClub(Club club) {
        this.club = club;
    }

    public BoardCategory getCategory() {
        return category;
    }

    public void setCategory(BoardCategory category) {
        this.category = category;
    }

    public String getTitle() {
        return title;
    }

    public void setTitle(String title) {
        this.title = title;
    }

    public LocalDate getDocDate() {
        return docDate;
    }

    public void setDocDate(LocalDate docDate) {
        this.docDate = docDate;
    }

    public String getNotes() {
        return notes;
    }

    public void setNotes(String notes) {
        this.notes = notes;
    }

}
