package fr.clubsportif.presences.repository;

import fr.clubsportif.presences.domain.BankCsvMapping;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface BankCsvMappingRepository extends JpaRepository<BankCsvMapping, Long> {

    Optional<BankCsvMapping> findByClubId(Long clubId);
}
