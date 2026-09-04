package fr.clubsportif.presences.repository;

import fr.clubsportif.presences.domain.Backup;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.Instant;
import java.util.List;

public interface BackupRepository extends JpaRepository<Backup, Long> {

    /**
     * Liste sans le contenu.
     *
     * Une projection d'interface plutot qu'une requete ecrite a la main : Spring
     * Data ne selectionne alors que ces colonnes, et la page n'a pas a charger
     * plusieurs megaoctets de JSON pour afficher des dates et des tailles.
     */
    List<Summary> findAllByOrderByCreatedAtDesc();

    /** Une ligne de la liste, sans le contenu. */
    interface Summary {

        Long getId();

        Instant getCreatedAt();

        Backup.Origin getOrigin();

        String getLabel();

        int getRowCount();

        int getSizeBytes();

        String getCreatedBy();
    }
}
