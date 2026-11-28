package fr.clubsportif.presences.web.form;

import fr.clubsportif.presences.domain.TrainingGroup;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.springframework.format.annotation.DateTimeFormat;

import java.time.LocalTime;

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

    /**
     * Les heures propres a un jour, indexees par nom de jour.
     *
     * <h2>Pourquoi des chaines et non des LocalTime</h2>
     * Parce qu'un champ horaire laisse vide poste une chaine vide, et que Spring
     * refuse de convertir « » en {@code LocalTime} : la fiche revenait en erreur
     * de liaison sur un champ que l'utilisateur avait le droit de ne pas
     * remplir. On recoit du texte, on le convertit ici, et ce qui est vide vaut
     * « pas d'exception pour ce jour-la ».
     */
    private java.util.Map<String, String> debuts = new java.util.HashMap<>();

    private java.util.Map<String, String> fins = new java.util.HashMap<>();

    public java.util.Map<String, String> getDebuts() {
        return debuts;
    }

    public void setDebuts(java.util.Map<String, String> debuts) {
        this.debuts = debuts == null ? new java.util.HashMap<>() : debuts;
    }

    public java.util.Map<String, String> getFins() {
        return fins;
    }

    public void setFins(java.util.Map<String, String> fins) {
        this.fins = fins == null ? new java.util.HashMap<>() : fins;
    }

    /** L'heure saisie pour ce jour, ou null. Tolerante : « 18:30 » comme « 18:30:00 ». */
    public LocalTime debutDe(java.time.DayOfWeek jour) {
        return heure(debuts.get(jour.name()));
    }

    public LocalTime finDe(java.time.DayOfWeek jour) {
        return heure(fins.get(jour.name()));
    }

    private static LocalTime heure(String saisie) {
        if (saisie == null || saisie.isBlank()) {
            return null;
        }
        try {
            return LocalTime.parse(saisie.trim().length() == 5 ? saisie.trim() + ":00" : saisie.trim());
        } catch (java.time.format.DateTimeParseException e) {
            // Une heure illisible vaut « rien de particulier ce jour-la » : le
            // groupe garde son creneau general, ce qui est toujours vrai, plutot
            // que de renvoyer la fiche entiere en erreur sur un champ accessoire.
            return null;
        }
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

        // Seuls les jours qui ont une exception remplissent ces cases. Les
        // autres restent vides a l'ecran, ce qui se lit « comme le creneau
        // general » — et non « pas d'horaire ».
        for (fr.clubsportif.presences.domain.GroupHoraire horaire : group.getHoraires()) {
            if (horaire.getJour() == null) {
                continue;
            }
            if (horaire.getDebut() != null) {
                form.getDebuts().put(horaire.getJour().name(), horaire.getDebut().toString().substring(0, 5));
            }
            if (horaire.getFin() != null) {
                form.getFins().put(horaire.getJour().name(), horaire.getFin().toString().substring(0, 5));
            }
        }
        return form;
    }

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

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getLocation() {
        return location;
    }

    public void setLocation(String location) {
        this.location = location;
    }

    public LocalTime getStartTime() {
        return startTime;
    }

    public void setStartTime(LocalTime startTime) {
        this.startTime = startTime;
    }

    public LocalTime getEndTime() {
        return endTime;
    }

    public void setEndTime(LocalTime endTime) {
        this.endTime = endTime;
    }

    public Long getResponsibleMonitorId() {
        return responsibleMonitorId;
    }

    public void setResponsibleMonitorId(Long responsibleMonitorId) {
        this.responsibleMonitorId = responsibleMonitorId;
    }

    public boolean isActive() {
        return active;
    }

    public void setActive(boolean active) {
        this.active = active;
    }

    public java.util.List<String> getDays() {
        return days;
    }

    public void setDays(java.util.List<String> days) {
        this.days = days;
    }
}
