package fr.clubsportif.presences.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import jakarta.validation.constraints.NotBlank;

import java.time.Instant;

/**
 * Une cle finale du repertoire du club : ce qui termine la technique.
 *
 * <h2>Pourquoi une liste a part, et non un champ de la defense</h2>
 * Parce qu'une meme defense se termine de plusieurs facons. Ecrire la cle
 * finale dans la defense aurait oblige a saisir la meme defense quatre fois
 * pour ses quatre fins possibles, et a les corriger quatre fois. La defense
 * declare donc les cles qu'elle admet — voir
 * {@link CoursTechnique#getClesFinales()} — et la generation en pioche une.
 *
 * <p>Elle reste facultative : beaucoup de defenses n'en appellent aucune, et
 * une case vide sur la feuille de cours vaut mieux qu'une cle inventee.</p>
 */
@Entity
@Table(name = "cours_cle_finale",
        uniqueConstraints = @UniqueConstraint(name = "uk_cours_cle_nom",
                columnNames = {"club_id", "nom"}))
public class CoursCleFinale {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "club_id", nullable = false)
    private Club club;

    @NotBlank(message = "Le nom de la clé finale est obligatoire")
    @Column(nullable = false, length = 120)
    private String nom;

    @Column(nullable = false)
    private boolean actif = true;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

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

    public String getNom() {
        return nom;
    }

    public void setNom(String nom) {
        this.nom = nom;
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
