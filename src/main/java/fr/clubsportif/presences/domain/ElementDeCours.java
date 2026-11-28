package fr.clubsportif.presences.domain;

import jakarta.persistence.Column;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.MappedSuperclass;
import jakarta.validation.constraints.NotBlank;

import java.time.Instant;

/**
 * Une entree du catalogue technique d'un club : une attaque
 * ({@link CoursAttaque}) ou une cle finale ({@link CoursCleFinale}).
 *
 * <h2>Ce que fait {@code @MappedSuperclass}</h2>
 * Cette classe n'a pas de table a elle. Ses champs sont des colonnes de la
 * table de chaque classe qui en herite : {@code cours_attaque} et
 * {@code cours_cle_finale} ont toutes les deux {@code id}, {@code club_id},
 * {@code nom}, {@code actif} et {@code created_at}. Les ecrire ici une seule
 * fois ne change rien a la base.
 *
 * <p>Chaque classe fille garde son {@code @Table}, avec sa contrainte « un nom
 * par club ». Le message precis d'un nom vide (« Le nom de l'attaque est
 * obligatoire ») est donne par {@code CoursCatalogueService}, qui verifie le
 * nom avant d'enregistrer.</p>
 */
@MappedSuperclass
public abstract class ElementDeCours {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "club_id", nullable = false)
    private Club club;

    @NotBlank(message = "Le nom est obligatoire")
    @Column(nullable = false, length = 120)
    private String nom;

    /** Retire du programme sans etre efface : les cours deja donnes le citent encore. */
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
