package fr.clubsportif.presences.domain;

import jakarta.persistence.*;

import java.io.Serializable;
import java.time.Instant;
import java.util.Objects;

/**
 * « Cette personne a participe a ce sondage. »
 *
 * <h2>Pourquoi separee de la reponse</h2>
 * Un sondage anonyme doit tenir deux promesses contradictoires en apparence :
 * ne pas savoir qui a repondu quoi, et empecher quelqu'un de repondre deux
 * fois. Une colonne « auteur » sur la reponse aurait rendu l'anonymat
 * decoratif ; ne rien enregistrer du tout aurait ouvert la porte au bourrage
 * d'urne et rendu impossible la relance de ceux qui n'ont pas repondu.
 *
 * <p>Cette table dit donc uniquement <em>qu'</em>une personne a participe, sans
 * aucun lien vers SA reponse. Les deux informations existent, et rien ne permet
 * de les rapprocher.</p>
 *
 * <p>Elle ne concerne que les sondages ouverts aux personnes connectees : un
 * lien public ne sait pas qui le suit.</p>
 */
@Entity
@Table(name = "survey_participation")
public class SurveyParticipation {

    @EmbeddedId
    private Id id = new Id();

    @Column(name = "participated_at", nullable = false)
    private Instant participatedAt = Instant.now();

    public SurveyParticipation() {
    }

    public SurveyParticipation(Long surveyId, Long monitorId) {
        this.id = new Id(surveyId, monitorId);
        this.participatedAt = Instant.now();
    }

    /** La cle : un sondage, une personne. */
    @Embeddable
    public static class Id implements Serializable {

        @Column(name = "survey_id", nullable = false)
        private Long surveyId;

        @Column(name = "monitor_id", nullable = false)
        private Long monitorId;

        public Id() {
        }

        public Id(Long surveyId, Long monitorId) {
            this.surveyId = surveyId;
            this.monitorId = monitorId;
        }

        @Override
        public boolean equals(Object autre) {
            if (this == autre) {
                return true;
            }
            if (!(autre instanceof Id id)) {
                return false;
            }
            return Objects.equals(surveyId, id.surveyId) && Objects.equals(monitorId, id.monitorId);
        }

        @Override
        public int hashCode() {
            return Objects.hash(surveyId, monitorId);
        }

        // ----------------------------------------------------------- accesseurs

        public Long getSurveyId() {
            return surveyId;
        }

        public void setSurveyId(Long surveyId) {
            this.surveyId = surveyId;
        }

        public Long getMonitorId() {
            return monitorId;
        }

        public void setMonitorId(Long monitorId) {
            this.monitorId = monitorId;
        }
    }

    // ----------------------------------------------------------- accesseurs

    public Id getId() {
        return id;
    }

    public void setId(Id id) {
        this.id = id;
    }

    public Instant getParticipatedAt() {
        return participatedAt;
    }

    public void setParticipatedAt(Instant participatedAt) {
        this.participatedAt = participatedAt;
    }
}
