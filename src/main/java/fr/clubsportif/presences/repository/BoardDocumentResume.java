package fr.clubsportif.presences.repository;

import fr.clubsportif.presences.domain.BoardCategory;
import fr.clubsportif.presences.domain.FichierJoint;
import fr.clubsportif.presences.domain.Monitor;

import java.time.Instant;
import java.time.LocalDate;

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
        return FichierJoint.estLisibleEnLigne(contentType);
    }

    /** « 248 Ko », « 1,4 Mo » : le calcul est ecrit dans FichierJoint. */
    public String getTailleLabel() {
        return FichierJoint.tailleLisible(sizeBytes);
    }
}
