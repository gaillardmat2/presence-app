package fr.clubsportif.presences.domain;

import jakarta.persistence.*;

import java.util.List;

/** Une question d'un sondage, a sa place dans l'ordre. */
@Entity
@Table(name = "survey_question")
public class SurveyQuestion {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "survey_id", nullable = false)
    private Survey survey;

    /** Le rang, a partir de 1. C'est lui qui donne l'ordre, pas l'identifiant. */
    @Column(nullable = false)
    private int position;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private QuestionType type;

    @Column(nullable = false, length = 300)
    private String label;

    /** Une precision sous la question, quand l'intitule ne suffit pas. */
    @Column(length = 500)
    private String help;

    @Column(nullable = false)
    private boolean required = false;

    /** Les propositions, une par ligne. Vide pour les questions libres. */
    @Column(length = 2000)
    private String choices;

    @Transient
    public List<String> getChoixListe() {
        return QuestionType.choix(choices);
    }

    /** Le nom du champ dans le formulaire. Stable, et sans ambiguite. */
    @Transient
    public String getFieldName() {
        return "q" + id;
    }

    // ----------------------------------------------------------- accesseurs

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public Survey getSurvey() {
        return survey;
    }

    public void setSurvey(Survey survey) {
        this.survey = survey;
    }

    public int getPosition() {
        return position;
    }

    public void setPosition(int position) {
        this.position = position;
    }

    public QuestionType getType() {
        return type;
    }

    public void setType(QuestionType type) {
        this.type = type;
    }

    public String getLabel() {
        return label;
    }

    public void setLabel(String label) {
        this.label = label;
    }

    public String getHelp() {
        return help;
    }

    public void setHelp(String help) {
        this.help = help;
    }

    public boolean isRequired() {
        return required;
    }

    public void setRequired(boolean required) {
        this.required = required;
    }

    public String getChoices() {
        return choices;
    }

    public void setChoices(String choices) {
        this.choices = choices;
    }
}
