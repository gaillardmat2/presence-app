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
 * qui recoit les alertes.
 *
 * <p>Les seances ont lieu les jours que porte le groupe — un ou deux, n'importe
 * lesquels de la semaine. La version 1 les tenait tous le dimanche, et cette
 * phrase est restee ecrite ici longtemps apres que ce n'etait plus vrai ; voir
 * {@link #getScheduleLabel()}, ou la meme supposition avait survecu dans du
 * code.</p>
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


    // Pas de collection de moniteurs ici : depuis les clubs multiples, un
    // moniteur est rattache a un groupe par son ClubMembership, et non plus
    // directement. Cette collection n'etait utilisee nulle part ; ceux du groupe
    // se lisent par MonitorRepository.findByGroup..., qui fait la jointure.

    @OneToMany(mappedBy = "group")
    private List<Student> students = new ArrayList<>();

    /**
     * L'horaire du groupe en une phrase : « Mardi et jeudi · 18h30 – 20h00 ».
     *
     * <h2>Le jour se lit, il ne se suppose plus</h2>
     * Cette methode ecrivait « Dimanche » en dur. C'etait vrai de la version 1,
     * ou tous les cours avaient lieu le dimanche, et c'est reste ecrit apres
     * que les groupes ont eu leurs propres jours : le tableau de bord annoncait
     * donc dimanche pour un groupe du mardi, et rien dans l'ecran ne permettait
     * de s'en apercevoir — les heures, elles, etaient bien celles du groupe.
     * Une valeur fausse a cote de deux valeurs justes est la pire des trois.
     *
     * <p>Les heures viennent du groupe et n'ont jamais ete en cause ; elles
     * changent seulement de forme, « 18h30 » plutot que « 18:30:00 ». Un
     * groupe sans heure enregistree n'affiche que ses jours, au lieu de les
     * perdre tous les deux comme avant.</p>
     */
    public String getScheduleLabel() {
        String jours = getDaysLabel();
        String tete = jours.isEmpty()
                ? ""
                : Character.toUpperCase(jours.charAt(0)) + jours.substring(1);
        String heures = heuresLabel();
        if (heures.isEmpty()) {
            return tete;
        }
        return tete.isEmpty() ? heures : tete + " · " + heures;
    }

    /** « 18h30 – 20h00 », « a partir de 10h », ou rien. */
    private String heuresLabel() {
        if (startTime == null && endTime == null) {
            return "";
        }
        if (endTime == null) {
            return "à partir de " + heure(startTime);
        }
        if (startTime == null) {
            return "jusqu'à " + heure(endTime);
        }
        return heure(startTime) + " – " + heure(endTime);
    }

    /** L'heure a la francaise : « 10h » a l'heure pile, « 18h30 » sinon. */
    private static String heure(LocalTime moment) {
        return moment.getMinute() == 0
                ? moment.getHour() + "h"
                : String.format("%dh%02d", moment.getHour(), moment.getMinute());
    }
}
