package fr.clubsportif.presences.repository;

import fr.clubsportif.presences.domain.Club;
import fr.clubsportif.presences.domain.CoursCoherence;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface CoursCoherenceRepository extends JpaRepository<CoursCoherence, Long> {

    Optional<CoursCoherence> findByClub(Club club);
}
