package fr.clubsportif.presences.repository;

import fr.clubsportif.presences.domain.OpeningBalance;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface OpeningBalanceRepository extends JpaRepository<OpeningBalance, Long> {

    Optional<OpeningBalance> findByClubIdAndYear(Long clubId, int year);

    long countByClubId(Long clubId);
}
