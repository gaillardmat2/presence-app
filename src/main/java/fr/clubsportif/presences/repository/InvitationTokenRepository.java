package fr.clubsportif.presences.repository;

import fr.clubsportif.presences.domain.InvitationToken;
import fr.clubsportif.presences.domain.Monitor;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface InvitationTokenRepository extends JpaRepository<InvitationToken, Long> {

    Optional<InvitationToken> findByToken(String token);

    List<InvitationToken> findByMonitorOrderByCreatedAtDesc(Monitor monitor);

    void deleteByMonitor(Monitor monitor);
}
