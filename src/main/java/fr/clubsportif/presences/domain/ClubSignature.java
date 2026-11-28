package fr.clubsportif.presences.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;

/**
 * Signature manuscrite d'un club, stockee en base.
 *
 * <p>Volontairement dans sa propre table, sans relation JPA vers {@link Club} :
 * la fiche club est relue souvent, et y attacher les octets ferait transiter
 * l'image sur des ecrans qui n'affichent qu'un nom. Ici, les octets ne sont
 * lus que par l'apercu d'administration et par l'export des conventions.</p>
 *
 * <p>Sans {@code @Lob}, deliberement. Sur PostgreSQL, Hibernate traduit un
 * {@code @Lob byte[]} en {@code oid} : un large object stocke hors de la
 * table, qui survit a la suppression de sa ligne. Un {@code byte[]} nu se
 * mappe en {@code bytea}, ce que cree la migration V47.</p>
 */
@Entity
@Table(name = "club_signature")
public class ClubSignature {

    /**
     * Cle technique. Le club n'est pas la cle primaire : la sauvegarde et la
     * restauration reconnaissent une ligne a sa colonne {@code id}.
     */
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** Une signature par club. */
    @Column(name = "club_id", nullable = false, unique = true)
    private Long clubId;

    @Column(name = "content_type", nullable = false, length = 60)
    private String contentType;

    @Column(name = "data", nullable = false)
    private byte[] data;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt = Instant.now();

    // ----------------------------------------------------------- accesseurs

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public Long getClubId() {
        return clubId;
    }

    public void setClubId(Long clubId) {
        this.clubId = clubId;
    }

    public String getContentType() {
        return contentType;
    }

    public void setContentType(String contentType) {
        this.contentType = contentType;
    }

    public byte[] getData() {
        return data;
    }

    public void setData(byte[] data) {
        this.data = data;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(Instant updatedAt) {
        this.updatedAt = updatedAt;
    }
}
