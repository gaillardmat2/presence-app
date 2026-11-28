package fr.clubsportif.presences.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.JoinTable;
import jakarta.persistence.ManyToMany;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.time.Instant;
import java.util.LinkedHashSet;
import java.util.Set;

/**
 * Une technique : une attaque, la defense qu'on lui oppose, et la ceinture a
 * laquelle elle se voit.
 *
 * <h2>C'est la defense qui est l'unite</h2>
 * On saisit une defense, et on lui designe son attaque — jamais l'inverse. Une
 * attaque sans defense n'apprend rien ; une defense sans attaque ne se travaille
 * pas. Le nom de cette classe dit « technique » parce que c'est le couple qui
 * porte un sens pedagogique, mais le formulaire, lui, parle de defense : c'est
 * le mot du tapis.
 *
 * <h2>Le niveau est un plancher, pas une case</h2>
 * {@code niveau} dit a partir de quelle ceinture la technique se travaille.
 * Toutes les ceintures au-dessus doivent la connaitre : une technique vue pour
 * la blanche reste au programme de la noire, et c'est ce qui fait qu'une
 * ceinture haute revise pendant qu'une ceinture basse decouvre. La generation
 * lit donc « niveau au plus egal au groupe vise » — voir
 * {@link Belt#auMoins(Belt)}.
 *
 * <h2>Pourquoi les cles finales sont un ensemble</h2>
 * Une meme defense se termine de plusieurs facons, et on en choisit une le jour
 * du cours. Les declarer toutes ici, et piocher a la generation, evite de
 * dupliquer la defense autant de fois qu'elle a de fins.
 */
@Entity
@Table(name = "cours_technique",
        uniqueConstraints = @UniqueConstraint(name = "uk_cours_technique_nom",
                columnNames = {"club_id", "nom", "niveau"}))
public class CoursTechnique {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "club_id", nullable = false)
    private Club club;

    /**
     * Les attaques auxquelles cette defense repond.
     *
     * <h2>Plusieurs, et non une</h2>
     * Un ikkyo se travaille sur une saisie de poignet comme sur un coup de poing
     * direct. Avec une attaque unique, il fallait saisir la defense autant de
     * fois qu'elle avait d'attaques, et la corriger autant de fois — trois
     * lignes que rien ne reliait entre elles alors qu'elles designent le meme
     * geste.
     *
     * <p>{@code EAGER}, comme les cles finales et pour la meme raison : la
     * generation les lit pour tout le catalogue d'un coup, et une collection
     * paresseuse ferait une requete par defense.</p>
     */
    @ManyToMany(fetch = FetchType.EAGER)
    @JoinTable(name = "cours_technique_attaque",
            joinColumns = @JoinColumn(name = "technique_id"),
            inverseJoinColumns = @JoinColumn(name = "attaque_id"))
    private Set<CoursAttaque> attaques = new LinkedHashSet<>();

    /** Le nom de la defense, tel qu'on l'appelle au dojo. */
    @NotBlank(message = "Le nom de la défense est obligatoire")
    @Column(nullable = false, length = 160)
    private String nom;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private FamilleDefense famille = FamilleDefense.AUTRE;

    @NotNull(message = "La ceinture est obligatoire")
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 40)
    private Belt niveau;

    /**
     * Les fins possibles. {@code EAGER} a dessein : la generation les lit pour
     * toutes les techniques d'un club d'un seul coup, et une collection paresseuse
     * aurait produit une requete par technique — le cas d'ecole du N+1, sur le
     * chemin le plus chaud du module.
     */
    @ManyToMany(fetch = FetchType.EAGER)
    @JoinTable(name = "cours_technique_cle",
            joinColumns = @JoinColumn(name = "technique_id"),
            inverseJoinColumns = @JoinColumn(name = "cle_id"))
    private Set<CoursCleFinale> clesFinales = new LinkedHashSet<>();

    @Column(nullable = false)
    private boolean actif = true;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    /** Cette defense repond-elle a cette attaque ? */
    public boolean repondA(CoursAttaque attaque) {
        if (attaque == null || attaque.getId() == null) {
            return false;
        }
        for (CoursAttaque possible : attaques) {
            if (attaque.getId().equals(possible.getId())) {
                return true;
            }
        }
        return false;
    }

    /** « Saisie de poignet, coup de poing direct » — pour la fiche du catalogue. */
    public String getAttaquesLabel() {
        StringBuilder liste = new StringBuilder();
        for (CoursAttaque attaque : attaques) {
            if (liste.length() > 0) {
                liste.append(", ");
            }
            liste.append(attaque.getNom());
        }
        return liste.length() == 0 ? "—" : liste.toString();
    }

    /** Les attaques encore au programme parmi celles que cette defense accepte. */
    public java.util.List<CoursAttaque> attaquesActives() {
        java.util.List<CoursAttaque> actives = new java.util.ArrayList<>();
        for (CoursAttaque attaque : attaques) {
            if (attaque.isActif()) {
                actives.add(attaque);
            }
        }
        return actives;
    }

    // ----------------------------------------------------------- accesseurs

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public Club getClub() {
        return club;
    }

    public void setClub(Club club) {
        this.club = club;
    }

    public Set<CoursAttaque> getAttaques() {
        return attaques;
    }

    public void setAttaques(Set<CoursAttaque> attaques) {
        this.attaques = attaques;
    }

    public String getNom() {
        return nom;
    }

    public void setNom(String nom) {
        this.nom = nom;
    }

    public FamilleDefense getFamille() {
        return famille;
    }

    public void setFamille(FamilleDefense famille) {
        this.famille = famille;
    }

    public Belt getNiveau() {
        return niveau;
    }

    public void setNiveau(Belt niveau) {
        this.niveau = niveau;
    }

    public Set<CoursCleFinale> getClesFinales() {
        return clesFinales;
    }

    public void setClesFinales(Set<CoursCleFinale> clesFinales) {
        this.clesFinales = clesFinales;
    }

    public boolean isActif() {
        return actif;
    }

    public void setActif(boolean actif) {
        this.actif = actif;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }
}
