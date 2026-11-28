package fr.clubsportif.presences.domain;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Le cours d'un groupe, un jour donne.
 *
 * <h2>Un cours par groupe, meme quand deux groupes ont cours le meme soir</h2>
 * C'est la contrainte d'unicite {@code (group_id, seance_date)} qui le dit. Deux
 * groupes qui partagent un creneau ne partagent pas un niveau ni une histoire :
 * leur donner le meme cours reviendrait a ignorer le retour ecrit par l'un.
 *
 * <h2>Pourquoi le cours est stocke et non recalcule</h2>
 * Un cours qui a eu lieu ne doit plus changer. S'il etait recalcule a chaque
 * affichage, la moindre technique ajoutee au catalogue reecrirait retroactivement
 * ce que le club croit avoir travaille le mois dernier — et le commentaire
 * attache a ce cours ne parlerait plus de rien. La generation ne touche donc
 * jamais une seance passee.
 *
 * <h2>Le commentaire et la consigne sont deux champs</h2>
 * Le commentaire est ce que le moniteur a ecrit, mot pour mot, et il ne se
 * reecrit pas. La consigne est ce que l'assistant en a tire : une phrase courte
 * que la generation suivante applique. Les confondre aurait rendu impossible de
 * relire le retour d'origine — et c'est lui qui fait foi si la consigne se
 * revele mal comprise.
 */
@Entity
@Table(name = "cours_seance",
        uniqueConstraints = @UniqueConstraint(name = "uk_cours_seance_group_date",
                columnNames = {"group_id", "seance_date"}))
public class CoursSeance {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.EAGER, optional = false)
    @JoinColumn(name = "group_id", nullable = false)
    private TrainingGroup group;

    @Column(name = "seance_date", nullable = false)
    private LocalDate date;

    /** L'attaque du jour, commune a toutes les ceintures du cours. */
    @ManyToOne(fetch = FetchType.EAGER)
    @JoinColumn(name = "attaque_id")
    private CoursAttaque attaque;

    @Column(name = "generated_at", nullable = false)
    private Instant generatedAt = Instant.now();

    @Column(columnDefinition = "text")
    private String commentaire;

    @Column(name = "commentaire_at")
    private Instant commentaireAt;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "commentaire_by_id")
    private Monitor commentaireBy;

    @Column(columnDefinition = "text")
    private String consigne;

    /**
     * Les lignes du cours, tous niveaux confondus. {@code CascadeType.ALL} avec
     * {@code orphanRemoval} : regenerer un cours, c'est remplacer ses lignes, et
     * une ligne detachee de sa seance ne signifie rien.
     *
     * <p>Paresseuse, et c'est deliberé : l'ecran du calendrier affiche trente
     * seances dont il ne montre aucune ligne. En chargement immediat, ouvrir un
     * mois tirait huit cents lignes et leurs techniques pour n'en afficher
     * aucune. La fiche d'un cours, elle, les demande explicitement — voir
     * {@code CoursSeanceRepository.avecLignes}.</p>
     */
    @OneToMany(mappedBy = "seance", cascade = CascadeType.ALL, orphanRemoval = true,
            fetch = FetchType.LAZY)
    @OrderBy("rang asc")
    private List<CoursLigne> lignes = new ArrayList<>();

    public boolean aUnCommentaire() {
        return commentaire != null && !commentaire.isBlank();
    }

    /**
     * Ce cours a-t-il eu lieu ?
     *
     * <p>Le cours du jour en fait partie. Il a peut-etre ete donne ce soir, et
     * c'est la regle que suivent la generation — qui ne le reecrit pas — et le
     * catalogue — qui refuse de supprimer ce sur quoi il est bati. Une methode
     * qui repondrait « pas encore » pour aujourd'hui serait le contraire de ce
     * que fait le reste du module.</p>
     */
    public boolean estPassee() {
        return date != null && !date.isAfter(LocalDate.now());
    }

    /**
     * Les lignes rangees par ceinture, dans l'ordre de la progression.
     *
     * <p>Rendu ici plutot que dans le gabarit : Thymeleaf sait grouper, mais le
     * faire dans la vue disperse une regle d'ordre que le PDF, l'export et
     * l'ecran doivent partager.</p>
     */
    public Map<Belt, List<CoursLigne>> parNiveau() {
        Map<Belt, List<CoursLigne>> parNiveau = new LinkedHashMap<>();
        for (Belt niveau : Belt.of(BeltCategory.ADULTE)) {
            List<CoursLigne> duNiveau = new ArrayList<>();
            for (CoursLigne ligne : lignes) {
                if (ligne.getNiveau() == niveau) {
                    duNiveau.add(ligne);
                }
            }
            if (!duNiveau.isEmpty()) {
                parNiveau.put(niveau, duNiveau);
            }
        }
        return parNiveau;
    }

    /** Pour le gabarit : une liste de paires se parcourt, une Map de moins bon gre. */
    public List<Bloc> getBlocs() {
        List<Bloc> blocs = new ArrayList<>();
        for (Map.Entry<Belt, List<CoursLigne>> entree : parNiveau().entrySet()) {
            blocs.add(new Bloc(entree.getKey(), entree.getValue()));
        }
        return blocs;
    }

    /** Une ceinture et ses quatre defenses. */
    public record Bloc(Belt niveau, List<CoursLigne> lignes) {

        public Belt getNiveau() {
            return niveau;
        }

        public List<CoursLigne> getLignes() {
            return lignes;
        }

        public String getLibelle() {
            return niveau == null ? "" : niveau.getLabel();
        }
    }

    // ----------------------------------------------------------- accesseurs

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public TrainingGroup getGroup() {
        return group;
    }

    public void setGroup(TrainingGroup group) {
        this.group = group;
    }

    public LocalDate getDate() {
        return date;
    }

    public void setDate(LocalDate date) {
        this.date = date;
    }

    public CoursAttaque getAttaque() {
        return attaque;
    }

    public void setAttaque(CoursAttaque attaque) {
        this.attaque = attaque;
    }

    public Instant getGeneratedAt() {
        return generatedAt;
    }

    public void setGeneratedAt(Instant generatedAt) {
        this.generatedAt = generatedAt;
    }

    public String getCommentaire() {
        return commentaire;
    }

    public void setCommentaire(String commentaire) {
        this.commentaire = commentaire;
    }

    public Instant getCommentaireAt() {
        return commentaireAt;
    }

    public void setCommentaireAt(Instant commentaireAt) {
        this.commentaireAt = commentaireAt;
    }

    public Monitor getCommentaireBy() {
        return commentaireBy;
    }

    public void setCommentaireBy(Monitor commentaireBy) {
        this.commentaireBy = commentaireBy;
    }

    public String getConsigne() {
        return consigne;
    }

    public void setConsigne(String consigne) {
        this.consigne = consigne;
    }

    public List<CoursLigne> getLignes() {
        return lignes;
    }

    public void setLignes(List<CoursLigne> lignes) {
        this.lignes = lignes;
    }
}
