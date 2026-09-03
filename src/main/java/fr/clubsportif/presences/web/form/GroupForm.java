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
        return form;
    }
}
