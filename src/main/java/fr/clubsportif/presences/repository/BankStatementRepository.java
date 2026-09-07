package fr.clubsportif.presences.repository;

import fr.clubsportif.presences.domain.BankStatement;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface BankStatementRepository extends JpaRepository<BankStatement, Long> {

    List<BankStatement> findByClubIdOrderByImportedAtDesc(Long clubId);
}
