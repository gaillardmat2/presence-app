package fr.clubsportif.presences.repository;

import fr.clubsportif.presences.domain.Monitor;
import fr.clubsportif.presences.domain.PasswordResetToken;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface PasswordResetTokenRepository extends JpaRepository<PasswordResetToken, Long> {

    Optional<PasswordResetToken> findByToken(String token);

    void deleteByMonitor(Monitor monitor);
}
