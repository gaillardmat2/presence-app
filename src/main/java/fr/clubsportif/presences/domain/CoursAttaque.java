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
 * Une attaque du repertoire du club.
 *
 * <h2>Pourquoi elles ont leur propre table</h2>
 * Parce qu'elles sont peu nombreuses et qu'elles reviennent sans cesse. Les
 * ressaisir sur chaque defense aurait produit, en quelques semaines, trois
 * orthographes de la meme attaque — et un cours qui croit travailler deux
 * attaques quand il n'en travaille qu'une. Une liste fermee, choisie dans un
 * menu, rend cette derive impossible et permet de renommer une attaque en un
 * seul endroit.
 *
 * <h2>Desactiver plutot que supprimer</h2>
 * Une attaque qui sort du programme reste attachee aux cours deja donnes : la
 * supprimer effacerait ce qui a reellement ete travaille. {@code actif} la
 * retire des listes de saisie et de la generation, sans toucher au passe.
 */
@Entity
@Table(name = "cours_attaque",
        uniqueConstraints = @UniqueConstraint(name = "uk_cours_attaque_nom",
                columnNames = {"club_id", "nom"}))
public class CoursAttaque {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "club_id", nullable = false)
    private Club club;

    @NotBlank(message = "Le nom de l'attaque est obligatoire")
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
