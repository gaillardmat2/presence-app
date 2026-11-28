package fr.clubsportif.presences.domain;

import jakarta.persistence.*;

import java.time.Instant;
import java.time.LocalDate;

/** Un document du conseil d'administration : PV, statuts, budget, courrier. */
@Entity
@Table(name = "board_document")
public class BoardDocument {

    /** Les types que le navigateur sait afficher sans rien telecharger. */
    private static final java.util.Set<String> LISIBLES = java.util.Set.of(
            "application/pdf", "image/png", "image/jpeg", "image/webp", "text/plain");

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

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

    @Column(name = "file_name", nullable = false, length = 200)
    private String fileName;

    @Column(name = "content_type", nullable = false, length = 100)
    private String contentType;

    @Column(name = "size_bytes", nullable = false)
    private long sizeBytes;

    @Column(nullable = false)
    private byte[] content;

    @Column(length = 500)
    private String notes;

    @Column(name = "uploaded_at", nullable = false)
    private Instant uploadedAt = Instant.now();

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "uploaded_by_id")
    private Monitor uploadedBy;

    /** Affichable dans le navigateur, ou seulement telechargeable (Word, Excel…). */
    public boolean isLisibleEnLigne() {
        return contentType != null && LISIBLES.contains(contentType.toLowerCase());
    }

    public String getTailleLabel() {
        if (sizeBytes < 1024) {
            return sizeBytes + " o";
        }
        if (sizeBytes < 1024 * 1024) {
            return Math.round(sizeBytes / 1024f) + " Ko";
        }
        return String.format("%.1f Mo", sizeBytes / (1024f * 1024f)).replace('.', ',');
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

    public String getFileName() {
        return fileName;
    }

    public void setFileName(String fileName) {
        this.fileName = fileName;
    }

    public String getContentType() {
        return contentType;
    }

    public void setContentType(String contentType) {
        this.contentType = contentType;
    }

    public long getSizeBytes() {
        return sizeBytes;
    }

    public void setSizeBytes(long sizeBytes) {
        this.sizeBytes = sizeBytes;
    }

    public byte[] getContent() {
        return content;
    }

    public void setContent(byte[] content) {
        this.content = content;
    }

    public String getNotes() {
        return notes;
    }

    public void setNotes(String notes) {
        this.notes = notes;
    }

    public Instant getUploadedAt() {
        return uploadedAt;
    }

    public void setUploadedAt(Instant uploadedAt) {
        this.uploadedAt = uploadedAt;
    }

    public Monitor getUploadedBy() {
        return uploadedBy;
    }

    public void setUploadedBy(Monitor uploadedBy) {
        this.uploadedBy = uploadedBy;
    }
}
