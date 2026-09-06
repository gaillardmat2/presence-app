package fr.clubsportif.presences.web.form;

import fr.clubsportif.presences.domain.TrainingGroup;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Getter;
import lombok.Setter;
import org.springframework.format.annotation.DateTimeFormat;

import java.time.LocalTime;

@Getter
@Setter
public class GroupForm {

    private Long id;

    @NotNull(message = "Le club est obligatoire")
    private Long clubId;

    @NotBlank(message = "Le nom du groupe est obligatoire")
    private String name;

    private String location;

    @DateTimeFormat(pattern = "HH:mm")
    private LocalTime startTime = LocalTime.of(10, 0);

    @DateTimeFormat(pattern = "HH:mm")
    private LocalTime endTime = LocalTime.of(11, 30);

    /** Moniteur responsable : doit appartenir au groupe. */
    private Long responsibleMonitorId;

    private boolean active = true;

    /**
     * Jours d'entrainement coches. Une liste de noms de {@link java.time.DayOfWeek},
     * telle que la rend un groupe de cases a cocher.
     */
    private java.util.List<String> days = new java.util.ArrayList<>();

    public java.util.Set<java.time.DayOfWeek> daysAsSet() {
        java.util.Set<java.time.DayOfWeek> jours = new java.util.LinkedHashSet<>();
        for (String nom : days) {
            for (java.time.DayOfWeek jour : fr.clubsportif.presences.domain.TrainingDays.ALLOWED) {
                if (jour.name().equals(nom)) {
                    jours.add(jour);
                }
            }
        }
        return jours;
    }

    public boolean hasDay(String nom) {
        return days.contains(nom);
    }


    public static GroupForm of(TrainingGroup group) {
        GroupForm form = new GroupForm();
        form.setId(group.getId());
        form.setClubId(group.getClub() == null ? null : group.getClub().getId());
        form.setName(group.getName());
        form.setLocation(group.getLocation());
        form.setStartTime(group.getStartTime());
        form.setEndTime(group.getEndTime());
        form.setResponsibleMonitorId(
                group.getResponsibleMonitor() == null ? null : group.getResponsibleMonitor().getId());
        form.setActive(group.isActive());
        form.setDays(new java.util.ArrayList<>(
                group.getDays().stream().map(Enum::name).toList()));
        return form;
    }
}
