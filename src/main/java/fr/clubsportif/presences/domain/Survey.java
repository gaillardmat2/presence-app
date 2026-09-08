package fr.clubsportif.presences.domain;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * Un sondage : un titre, des questions, et des reponses.
 *
 * <h2>L'anonymat est une propriete du stockage</h2>
 * Un sondage anonyme n'enregistre <strong>aucun</strong> auteur sur ses
 * reponses. Ce n'est pas un masquage a l'affichage : il n'y a rien a demasquer.
 * C'est la seule facon de tenir la promesse faite en tete du formulaire, et
 * c'est aussi ce qui rend les reponses utilisables — on ne dit pas la meme chose
 * quand on sait qu'on est reconnu.
 *
 * <h2>Un sondage public est toujours anonyme</h2>
 * Le lien public ne sait pas qui le suit. Pretendre le contraire aurait donne un
 * nom saisi a la main, que rien ne verifie — pire que pas de nom du tout.
 */
@Entity
@Table(name = "survey")
@Getter
@Setter
public class Survey {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "club_id", nullable = false)
    private Club club;

    @Column(nullable = false, length = 160)
    private String title;

    @Column(length = 2000)
    private String description;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private SurveyStatus status = SurveyStatus.BROUILLON;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private SurveyAudience audience = SurveyAudience.CONNECTES;

    @Column(nullable = false)
    private boolean anonymous = false;

    /** Le secret qui donne acces au formulaire public. Null pour un sondage interne. */
    @Column(name = "public_token", length = 48)
    private String publicToken;

    @Column(name = "opens_on")
    private LocalDate opensOn;

    @Column(name = "closes_on")
    private LocalDate closesOn;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "created_by_id")
    private Monitor createdBy;

    @OneToMany(mappedBy = "survey", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("position asc")
    private List<SurveyQuestion> questions = new ArrayList<>();

    /**
     * Le sondage accepte-t-il une reponse maintenant ?
     *
     * <p>Trois conditions, et l'ordre importe pour le message d'accueil : ferme
     * n'est pas la meme chose que « pas encore ouvert ».</p>
     */
    @Transient
    public boolean isOuvertMaintenant() {
        if (status != SurveyStatus.OUVERT) {
            return false;
        }
        LocalDate aujourdhui = LocalDate.now();
        if (opensOn != null && aujourdhui.isBefore(opensOn)) {
            return false;
        }
        return closesOn == null || !aujourdhui.isAfter(closesOn);
    }

    /** Ouvert au sens du statut, mais pas encore a sa date de debut. */
    @Transient
    public boolean isEnAttente() {
        return status == SurveyStatus.OUVERT
                && opensOn != null && LocalDate.now().isBefore(opensOn);
    }

    /** La date limite est passee, sans que personne ait ferme le sondage. */
    @Transient
    public boolean isEchu() {
        return status == SurveyStatus.OUVERT
                && closesOn != null && LocalDate.now().isAfter(closesOn);
    }

    @Transient
    public boolean isPublic() {
        return audience == SurveyAudience.PUBLIC;
    }

    /**
     * Un sondage public est anonyme, qu'on l'ait coche ou non.
     *
     * <p>La question se pose partout — a l'enregistrement d'une reponse, a
     * l'affichage des resultats, a l'export. Y repondre a un seul endroit evite
     * qu'un des trois oublie la regle et nomme quelqu'un.</p>
     */
    @Transient
    public boolean isReellementAnonyme() {
        return anonymous || audience == SurveyAudience.PUBLIC;
    }

    @Transient
    public boolean isModifiable() {
        return status == SurveyStatus.BROUILLON;
    }
}
