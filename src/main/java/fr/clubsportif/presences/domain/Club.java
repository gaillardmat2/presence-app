package fr.clubsportif.presences.domain;

import jakarta.persistence.*;
import jakarta.validation.constraints.NotBlank;
import lombok.Getter;
import lombok.Setter;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * Un club sportif. L'application est multi-clubs : chaque club est etanche,
 * un moniteur n'appartient qu'a un seul club.
 */
@Entity
@Table(name = "club")
@Getter
@Setter
public class Club {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @NotBlank(message = "Le nom du club est obligatoire")
    @Column(nullable = false, length = 120)
    private String name;

    @Column(length = 120)
    private String city;

    @Column(name = "contact_email", length = 180)
    private String contactEmail;

    @Column(nullable = false)
    private boolean active = true;

    /**
     * Surcharge du seuil d'absences consecutives declenchant une alerte.
     * Null : on utilise le parametre systeme defini par le sysadmin.
     */
    @Column(name = "absence_threshold_weeks")
    private Integer absenceThresholdWeeks;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    @OneToMany(mappedBy = "club")
    private List<TrainingGroup> groups = new ArrayList<>();

    public String getDisplayName() {
        return city == null || city.isBlank() ? name : name + " (" + city + ")";
    }
}
