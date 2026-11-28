package fr.clubsportif.presences.domain;

import jakarta.persistence.*;

import java.util.List;

/**
 * Ce qui a ete repondu a une question.
 *
 * <p>Un choix multiple range ses valeurs une par ligne. Une table de valeurs
 * aurait ete plus propre en theorie ; en pratique une reponse ne se relit
 * jamais qu'entiere, et un sondage de trente questions serait devenu trente
 * jointures.</p>
 */
@Entity
@Table(name = "survey_answer")
public class SurveyAnswer {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "response_id", nullable = false)
    private SurveyResponse response;

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "question_id", nullable = false)
    private SurveyQuestion question;

    @Column(name = "value", length = 4000)
    private String value;

    /** Les valeurs cochees, pour une question a choix multiple. */
    @Transient
    public List<String> getValeurs() {
        return QuestionType.choix(value);
    }

    /** Sur une ligne, pour un tableau ou un export. */
    @Transient
    public String getValeurPlate() {
        return value == null ? "" : value.replace("\n", " ; ");
    }

    // ----------------------------------------------------------- accesseurs

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public SurveyResponse getResponse() {
        return response;
    }

    public void setResponse(SurveyResponse response) {
        this.response = response;
    }

    public SurveyQuestion getQuestion() {
        return question;
    }

    public void setQuestion(SurveyQuestion question) {
        this.question = question;
    }

    public String getValue() {
        return value;
    }

    public void setValue(String value) {
        this.value = value;
    }
}
