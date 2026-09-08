package fr.clubsportif.presences.repository;

import fr.clubsportif.presences.domain.SurveyAnswer;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface SurveyAnswerRepository extends JpaRepository<SurveyAnswer, Long> {

    /**
     * Toutes les reponses d'un sondage, d'un coup.
     *
     * <p>Une par une, la synthese d'un sondage de trente questions et cent
     * reponses ferait trois mille requetes. On lit tout, et on regroupe en
     * memoire — quelques milliers de lignes de texte tiennent sans peine.</p>
     */
    @Query("""
            select a from SurveyAnswer a
             where a.response.survey.id = :surveyId
             order by a.response.id asc, a.question.position asc
            """)
    List<SurveyAnswer> ofSurvey(@Param("surveyId") Long surveyId);
}
