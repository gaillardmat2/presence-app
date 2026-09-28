package fr.clubsportif.presences.repository;

import fr.clubsportif.presences.domain.BoardDocument;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface BoardDocumentRepository extends JpaRepository<BoardDocument, Long> {

    long countByClub_Id(Long clubId);

    /** La liste d'un club, sans le contenu des fichiers. Voir {@link BoardDocumentResume}. */
    @Query("""
            select new fr.clubsportif.presences.repository.BoardDocumentResume(
                       d.id, d.category, d.title, d.docDate, d.fileName, d.contentType,
                       d.sizeBytes, d.notes, d.uploadedAt, d.uploadedBy)
              from BoardDocument d
             where d.club.id = :clubId
             order by d.docDate desc nulls last, d.uploadedAt desc
            """)
    List<BoardDocumentResume> resumesDuClub(@Param("clubId") Long clubId);
}
