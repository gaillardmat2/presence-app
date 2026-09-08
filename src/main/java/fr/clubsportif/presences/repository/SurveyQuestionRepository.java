package fr.clubsportif.presences.repository;

import fr.clubsportif.presences.domain.SurveyQuestion;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface SurveyQuestionRepository extends JpaRepository<SurveyQuestion, Long> {

    List<SurveyQuestion> findBySurveyIdOrderByPositionAsc(Long surveyId);

    long countBySurveyId(Long surveyId);
}
