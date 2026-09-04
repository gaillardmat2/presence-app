package fr.clubsportif.presences.domain;

import jakarta.persistence.*;
import jakarta.validation.constraints.NotBlank;
import lombok.Getter;
import lombok.Setter;

import java.time.Instant;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;

/**
 * Un groupe d'un club : des eleves, des moniteurs, et un moniteur responsable
 * qui recoit les alertes. Les seances ont lieu le dimanche (version 1).
 */
@Entity
@Table(name = "training_group")
@Getter
@Setter
public class TrainingGroup {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "club_id", nullable = false)
    private Club club;

    @NotBlank(message = "Le nom du groupe est obligatoire")
    @Column(nullable = false, length = 120)
    private String name;

    @Column(length = 120)
    private String location;

    @Column(name = "start_time")
    private LocalTime startTime = LocalTime.of(10, 0);

    @Column(name = "end_time")
    private LocalTime endTime = LocalTime.of(11, 30);

    /**
     * Moniteur responsable du groupe : destinataire des pop-up et des alertes
     * d'absences repetees. Doit appartenir a ce groupe.
     */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "responsible_monitor_id")
    private Monitor responsibleMonitor;

    @Column(nullable = false)
    private boolean active = true;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    // Pas de collection de moniteurs ici : depuis les clubs multiples, un
    // moniteur est rattache a un groupe par son ClubMembership, et non plus
    // directement. Cette collection n'etait utilisee nulle part ; ceux du groupe
    // se lisent par MonitorRepository.findByGroup..., qui fait la jointure.

    @OneToMany(mappedBy = "group")
    private List<Student> students = new ArrayList<>();

    public String getScheduleLabel() {
        if (startTime == null) {
            return "Dimanche";
        }
        return endTime == null
                ? "Dimanche " + startTime
                : "Dimanche " + startTime + " - " + endTime;
    }
}
