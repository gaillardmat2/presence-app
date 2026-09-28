package fr.clubsportif.presences.repository;

import fr.clubsportif.presences.domain.BoardCategory;
import fr.clubsportif.presences.domain.Monitor;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Set;

/**
 * Une ligne de la liste du depot : tout sauf les octets du fichier.
 *
 * <p>Charger le contenu pour afficher un tableau ferait passer tout le depot en
 * memoire a chaque ouverture de la page. Les octets ne se lisent qu'a
 * l'ouverture d'un document, un par un.</p>
 */
public record BoardDocumentResume(Long id,
                                  BoardCategory category,
                                  String title,
                                  LocalDate docDate,
                                  String fileName,
                                  String contentType,
                                  long sizeBytes,
                                  String notes,
                                  Instant uploadedAt,
                                  Monitor uploadedBy) {

    /** Ce que le navigateur sait afficher sans telecharger. */
    private static final Set<String> LISIBLES = Set.of(
            "application/pdf", "image/png", "image/jpeg", "image/webp", "text/plain");

    // Les gabarits lisent des getX()/isX(), pas l'accesseur canonique d'un record.
    public Long getId() {
        return id;
    }

    public BoardCategory getCategory() {
        return category;
    }

    public String getTitle() {
        return title;
    }

    public LocalDate getDocDate() {
        return docDate;
    }

    public String getFileName() {
        return fileName;
    }

    public String getContentType() {
        return contentType;
    }

    public String getNotes() {
        return notes;
    }

    public Instant getUploadedAt() {
        return uploadedAt;
    }

    public Monitor getUploadedBy() {
        return uploadedBy;
    }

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
