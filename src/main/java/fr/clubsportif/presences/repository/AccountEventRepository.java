package fr.clubsportif.presences.repository;

import fr.clubsportif.presences.domain.AccountEvent;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.Instant;
import java.util.List;

public interface AccountEventRepository extends JpaRepository<AccountEvent, Long> {

    List<AccountEvent> findByMonitorIdOrderByCreatedAtDesc(Long monitorId, Limit limit);

    long countByMonitorId(Long monitorId);

    /** Evenements survenus depuis la derniere ouverture de l'ecran des notifications. */
    long countByMonitorIdAndCreatedAtAfter(Long monitorId, Instant since);

    /** Purge des lignes les plus anciennes : le journal ne doit pas grossir sans fin. */
    void deleteByMonitorIdAndIdLessThan(Long monitorId, Long id);
}
