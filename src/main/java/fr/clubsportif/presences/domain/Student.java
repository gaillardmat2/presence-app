package fr.clubsportif.presences.domain;

import jakarta.persistence.*;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import lombok.Getter;
import lombok.Setter;

import java.time.Instant;
import java.time.LocalDate;

/**
 * Un eleve, rattache a un seul groupe. Les coordonnees sont facultatives a la
 * creation : l'application demande leur completion quand une alerte survient.
 */
@Entity
@Table(name = "student")
@Getter
@Setter
public class Student {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "group_id", nullable = false)
    private TrainingGroup group;

    @NotBlank(message = "Le prenom est obligatoire")
    @Column(name = "first_name", nullable = false, length = 80)
    private String firstName;

    @NotBlank(message = "Le nom est obligatoire")
    @Column(name = "last_name", nullable = false, length = 80)
    private String lastName;

    @Column(name = "birth_date")
    private LocalDate birthDate;

    @Column(name = "student_phone", length = 40)
    private String studentPhone;

    @Email(message = "Adresse e-mail invalide")
    @Column(name = "student_email", length = 180)
    private String studentEmail;

    @Column(name = "guardian_name", length = 160)
    private String guardianName;

    @Column(name = "guardian_phone", length = 40)
    private String guardianPhone;

    @Email(message = "Adresse e-mail invalide")
    @Column(name = "guardian_email", length = 180)
    private String guardianEmail;

    @Column(length = 500)
    private String notes;

    /**
     * Date de la derniere photo deposee, ou null s'il n'y en a pas.
     *
     * Porte deux roles a elle seule : dire qu'une photo existe, sans lire les
     * octets, et servir de numero de version dans l'URL — ce qui autorise une
     * mise en cache longue tout en invalidant l'image des qu'elle change.
     */
    @Column(name = "photo_updated_at")
    private Instant photoUpdatedAt;

    public boolean hasPhoto() {
        return photoUpdatedAt != null;
    }

    /** Version de l'URL de la photo. */
    public Long getPhotoVersion() {
        return photoUpdatedAt == null ? null : photoUpdatedAt.toEpochMilli();
    }

    /**
     * Jours d'entrainement, en clair : « SUNDAY,SATURDAY ». Voir
     * {@link fr.clubsportif.presences.domain.TrainingDays} pour le format et la
     * regle qui s'y attache.
     */
    @Column(name = "training_days", nullable = false, length = 60)
    private String trainingDays = TrainingDays.DEFAULT;

    public java.util.Set<java.time.DayOfWeek> getDays() {
        return TrainingDays.parse(trainingDays);
    }

    public void setDays(java.util.Set<java.time.DayOfWeek> jours) {
        this.trainingDays = TrainingDays.format(jours);
    }

    /** « dimanche », « mardi et samedi ». */
    public String getDaysLabel() {
        return TrainingDays.label(getDays());
    }

    public boolean trainsOn(java.time.DayOfWeek jour) {
        return getDays().contains(jour);
    }


    @Column(nullable = false)
    private boolean active = true;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "created_by_id")
    private Monitor createdBy;

    public String getFullName() {
        return firstName + " " + lastName;
    }

    public String getInitials() {
        String a = firstName == null || firstName.isBlank() ? "" : firstName.substring(0, 1);
        String b = lastName == null || lastName.isBlank() ? "" : lastName.substring(0, 1);
        return (a + b).toUpperCase();
    }

    /**
     * Vrai si on sait joindre quelqu'un : un nom de responsable et au moins un
     * moyen de contact, telephone ou e-mail, sur l'eleve ou son responsable.
     */
    public boolean isContactComplete() {
        boolean hasName = guardianName != null && !guardianName.isBlank();
        boolean hasReach = notBlank(guardianPhone) || notBlank(guardianEmail)
                || notBlank(studentPhone) || notBlank(studentEmail);
        return hasName && hasReach;
    }

    private boolean notBlank(String value) {
        return value != null && !value.isBlank();
    }
}
