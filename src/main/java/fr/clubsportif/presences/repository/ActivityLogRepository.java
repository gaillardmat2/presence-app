package fr.clubsportif.presences.repository;

import fr.clubsportif.presences.domain.ActivityLog;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

import java.util.List;

public interface ActivityLogRepository extends JpaRepository<ActivityLog, Long> {

    List<ActivityLog> findAllByOrderByCreatedAtDesc(Pageable pageable);

    /**
     * Purge du lundi : interactions sans code HTTP.
     * Conserve les erreurs et toute ligne porteuse d'un code HTTP.
     */
    @Modifying(clearAutomatically = true)
    @Query("""
            delete from ActivityLog a
             where a.erreur = false
               and a.httpStatus is null
            """)
    int deletePurgeables();
}
