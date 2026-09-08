package fr.clubsportif.presences.repository;

import fr.clubsportif.presences.domain.SurveyResponse;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface SurveyResponseRepository extends JpaRepository<SurveyResponse, Long> {

    List<SurveyResponse> findBySurveyIdOrderBySubmittedAtAsc(Long surveyId);

    long countBySurveyId(Long surveyId);
}
