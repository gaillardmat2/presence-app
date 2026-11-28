package fr.clubsportif.presences.domain;

import jakarta.persistence.Column;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.MappedSuperclass;

import java.time.Instant;

/**
 * Un lien envoye par e-mail, qui ne sert qu'une fois et pas indefiniment :
 * l'invitation a creer son compte ({@link InvitationToken}) et la
 * reinitialisation du mot de passe ({@link PasswordResetToken}).
 *
 * <h2>Ce que fait {@code @MappedSuperclass}</h2>
 * Cette classe n'a pas de table a elle. Ses champs sont des colonnes de la
 * table de chaque classe qui en herite : {@code invitation_token} et
 * {@code password_reset_token} ont toutes les deux {@code id}, {@code token},
 * {@code monitor_id}, {@code expires_at}, {@code used_at} et
 * {@code created_at}. Les ecrire ici une seule fois ne change rien a la base.
 *
 * <p>Chaque classe fille garde son {@code @Table}, avec sa contrainte
 * d'unicite sur {@code token} — elle porte un nom different dans chaque
 * table.</p>
 */
@MappedSuperclass
public abstract class JetonAUsageUnique {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** La valeur aleatoire placee dans le lien. */
    @Column(nullable = false, length = 100)
    private String token;

    /** La personne a qui le lien a ete envoye. */
    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "monitor_id", nullable = false)
    private Monitor monitor;

    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;

    /** Rempli au premier usage : le lien ne marche plus ensuite. */
    @Column(name = "used_at")
    private Instant usedAt;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    /** Le lien marche-t-il encore ? Ni deja servi, ni perime. */
    public boolean isUsable() {
        return usedAt == null && expiresAt.isAfter(Instant.now());
    }

    // ----------------------------------------------------------- accesseurs

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getToken() {
        return token;
    }

    public void setToken(String token) {
        this.token = token;
    }

    public Monitor getMonitor() {
        return monitor;
    }

    public void setMonitor(Monitor monitor) {
        this.monitor = monitor;
    }

    public Instant getExpiresAt() {
        return expiresAt;
    }

    public void setExpiresAt(Instant expiresAt) {
        this.expiresAt = expiresAt;
    }

    public Instant getUsedAt() {
        return usedAt;
    }

    public void setUsedAt(Instant usedAt) {
        this.usedAt = usedAt;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }
}
