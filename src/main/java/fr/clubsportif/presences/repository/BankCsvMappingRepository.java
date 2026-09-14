package fr.clubsportif.presences.repository;

import fr.clubsportif.presences.domain.BankCsvMapping;
import fr.clubsportif.presences.domain.Banque;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface BankCsvMappingRepository extends JpaRepository<BankCsvMapping, Long> {

    /**
     * Le reglage pose pour cette banque dans ce club.
     *
     * <p>C'est la bonne question depuis qu'un club peut tenir deux comptes :
     * {@code findByClubId} rendait « le » reglage du club, ce qui n'a plus de
     * sens des qu'il y en a deux — et rendrait l'un ou l'autre selon l'ordre de
     * la base.</p>
     */
    Optional<BankCsvMapping> findByClubIdAndBank(Long clubId, Banque bank);

    /** Tous les reglages d'un club, pour les montrer ensemble. */
    List<BankCsvMapping> findByClubIdOrderByBankAsc(Long clubId);
}
