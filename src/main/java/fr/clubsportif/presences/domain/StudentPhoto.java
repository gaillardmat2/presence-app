package fr.clubsportif.presences.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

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
public class StudentPhoto extends ImageStockee {

    /** Identifiant de l'eleve : cle primaire partagee. */
    @Id
    @Column(name = "student_id")
    private Long studentId;

    // ----------------------------------------------------------- accesseurs

    public Long getStudentId() {
        return studentId;
    }

    public void setStudentId(Long studentId) {
        this.studentId = studentId;
    }

}
