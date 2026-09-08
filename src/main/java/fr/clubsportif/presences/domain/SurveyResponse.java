package fr.clubsportif.presences.domain;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * Une reponse complete a un sondage.
 *
 * <p>{@link #monitor} reste <strong>vide</strong> sur un sondage anonyme et sur
 * un sondage public. Ce n'est pas un affichage qu'on masque : rien n'est ecrit,
 * donc rien n'est retrouvable. Voir {@link SurveyParticipation} pour ce qui,
 * malgre cela, permet de ne pas repondre deux fois.</p>
 */
@Entity
@Table(name = "survey_response")
@Getter
@Setter
public class SurveyResponse {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "survey_id", nullable = false)
    private Survey survey;

    @Column(name = "submitted_at", nullable = false)
    private Instant submittedAt = Instant.now();

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "monitor_id")
    private Monitor monitor;

    @OneToMany(mappedBy = "response", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<SurveyAnswer> answers = new ArrayList<>();
}
