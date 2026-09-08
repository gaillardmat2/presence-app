package fr.clubsportif.presences.repository;

import fr.clubsportif.presences.domain.SurveyParticipation;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface SurveyParticipationRepository
        extends JpaRepository<SurveyParticipation, SurveyParticipation.Id> {

    /**
     * Qui a deja participe. Rend des identifiants et rien d'autre : le lien
     * vers la reponse n'existe pas, et ne doit pas etre reconstitue.
     */
    @Query("select p.id.monitorId from SurveyParticipation p where p.id.surveyId = :surveyId")
    List<Long> monitorsAyantParticipe(@Param("surveyId") Long surveyId);

    long countById_SurveyId(Long surveyId);
}
