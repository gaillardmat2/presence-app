package fr.clubsportif.presences.repository;

import fr.clubsportif.presences.domain.FeeRate;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface FeeRateRepository extends JpaRepository<FeeRate, Long> {

    List<FeeRate> findByClubIdAndSeasonOrderByAmountCentsAsc(Long clubId, int season);

    List<FeeRate> findByClubIdOrderBySeasonDescAmountCentsAsc(Long clubId);

    long countByClubId(Long clubId);
}
