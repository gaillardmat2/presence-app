package fr.clubsportif.presences.repository;

import fr.clubsportif.presences.domain.Survey;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface SurveyRepository extends JpaRepository<Survey, Long> {

    List<Survey> findByClubIdOrderByCreatedAtDesc(Long clubId);

    Optional<Survey> findByPublicToken(String publicToken);

    long countByClubId(Long clubId);
}
