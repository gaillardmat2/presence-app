package fr.clubsportif.presences.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;

/**
 * Photo d'un eleve, stockee en base.
 *
 * Jumelle de {@link MonitorPhoto}, et pour les memes raisons : sa propre table,
 * sans relation JPA vers {@link Student}, de sorte que la feuille d'appel puisse
 * charger trente eleves sans traîner trente images derriere elle. L'existence
 * d'une photo se lit sur {@code Student.photoUpdatedAt}, sans toucher ici.
 */
@Entity
@Table(name = "student_photo")
public class StudentPhoto {

    /** Identifiant de l'eleve : cle primaire partagee. */
    @Id
    @Column(name = "student_id")
    private Long studentId;

    @Column(name = "content_type", nullable = false, length = 60)
    private String contentType;

    /**
     * Octets de l'image, en JPEG recadre.
     *
     * Volontairement SANS @Lob : sur PostgreSQL, Hibernate traduirait un
     * {@code @Lob byte[]} en {@code oid}, et la validation du schema echouerait
     * au demarrage — l'incident du 4 septembre.
     */
    @Column(name = "data", nullable = false)
    private byte[] data;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt = Instant.now();

    // ----------------------------------------------------------- accesseurs

    public Long getStudentId() {
        return studentId;
    }

    public void setStudentId(Long studentId) {
        this.studentId = studentId;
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
