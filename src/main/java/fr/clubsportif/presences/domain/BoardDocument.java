package fr.clubsportif.presences.domain;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.time.Instant;
import java.time.LocalDate;

/** Un document du conseil d'administration : PV, statuts, budget, courrier. */
@Entity
@Table(name = "board_document")
@Getter
@Setter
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
}
