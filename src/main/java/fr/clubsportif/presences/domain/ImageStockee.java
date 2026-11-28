package fr.clubsportif.presences.domain;

import jakarta.persistence.Column;
import jakarta.persistence.MappedSuperclass;

import java.time.Instant;

/**
 * Une image rangee dans sa propre table : la photo d'un moniteur
 * ({@link MonitorPhoto}), celle d'un eleve ({@link StudentPhoto}) et la
 * signature d'un club ({@link ClubSignature}).
 *
 * <h2>Ce que fait {@code @MappedSuperclass}</h2>
 * Cette classe n'a pas de table a elle. Ses trois champs sont des colonnes de
 * la table de CHAQUE classe qui en herite : {@code monitor_photo},
 * {@code student_photo} et {@code club_signature} ont toutes les trois
 * {@code content_type}, {@code data} et {@code updated_at}. Les ecrire ici une
 * seule fois ne change rien a la base.
 *
 * <p>Chaque classe fille garde ce qui lui est propre : sa cle (le moniteur,
 * l'eleve, ou un identifiant technique pour la signature) et son
 * {@code @Table}.</p>
 */
@MappedSuperclass
public abstract class ImageStockee {

    /** « image/jpeg », « image/png »… : le navigateur en a besoin pour l'afficher. */
    @Column(name = "content_type", nullable = false, length = 60)
    private String contentType;

    /**
     * Les octets de l'image.
     *
     * <p>Volontairement SANS {@code @Lob} : sur PostgreSQL, Hibernate traduit un
     * {@code @Lob byte[]} en {@code oid}, un « large object » stocke hors de la
     * table, qui survit a la suppression de sa ligne et demande un nettoyage a
     * part. Un {@code byte[]} nu se mappe en {@code bytea}, ce que creent les
     * migrations. Remettre {@code @Lob} ferait echouer le demarrage :
     * « wrong column type encountered in column [data] ».</p>
     */
    @Column(name = "data", nullable = false)
    private byte[] data;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt = Instant.now();

    // ----------------------------------------------------------- accesseurs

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
