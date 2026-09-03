package fr.clubsportif.presences.repository;

import fr.clubsportif.presences.domain.Club;
import fr.clubsportif.presences.domain.TrainingGroup;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface TrainingGroupRepository extends JpaRepository<TrainingGroup, Long> {

    List<TrainingGroup> findByClubOrderByNameAsc(Club club);

    List<TrainingGroup> findByClubAndActiveTrueOrderByNameAsc(Club club);

    List<TrainingGroup> findByActiveTrueOrderByNameAsc();

    List<TrainingGroup> findByClubIdOrderByNameAsc(Long clubId);

    long countByClub(Club club);
}
