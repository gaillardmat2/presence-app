package fr.clubsportif.presences.web.form;

import fr.clubsportif.presences.domain.Club;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class ClubForm {

    private Long id;

    @NotBlank(message = "Le nom du club est obligatoire")
    private String name;

    private String city;

    @Email(message = "Adresse e-mail invalide")
    private String contactEmail;

    /** Laisser vide pour utiliser le seuil systeme. */
    @Min(value = 1, message = "Le seuil doit valoir au moins 1")
    private Integer absenceThresholdWeeks;

    private boolean active = true;

    /** Jours ou le club tient cours, choisis a la creation. */
    private java.util.List<String> days = new java.util.ArrayList<>();

    /** Premier groupe de jours : son nom, et les jours qu'il couvre. */
    private String trackAName;
    private java.util.List<String> trackADays = new java.util.ArrayList<>();

    private String trackBName;
    private java.util.List<String> trackBDays = new java.util.ArrayList<>();

    public java.util.Set<java.time.DayOfWeek> daysAsSet() {
        return enJours(days);
    }

    public java.util.Set<java.time.DayOfWeek> trackAAsSet() {
        return enJours(trackADays);
    }

    public java.util.Set<java.time.DayOfWeek> trackBAsSet() {
        return enJours(trackBDays);
    }

    private java.util.Set<java.time.DayOfWeek> enJours(java.util.List<String> noms) {
        java.util.Set<java.time.DayOfWeek> jours = new java.util.LinkedHashSet<>();
        for (String nom : noms) {
            for (java.time.DayOfWeek jour : fr.clubsportif.presences.domain.TrainingDays.ALLOWED) {
                if (jour.name().equals(nom)) {
                    jours.add(jour);
                }
            }
        }
        return jours;
    }

    private static java.util.List<String> nomsDe(java.util.Set<java.time.DayOfWeek> jours) {
        return new java.util.ArrayList<>(jours.stream().map(Enum::name).toList());
    }

    public static ClubForm of(Club club) {
        ClubForm form = new ClubForm();
        form.setId(club.getId());
        form.setName(club.getName());
        form.setCity(club.getCity());
        form.setContactEmail(club.getContactEmail());
        form.setAbsenceThresholdWeeks(club.getAbsenceThresholdWeeks());
        form.setActive(club.isActive());
        form.setDays(nomsDe(club.getDays()));
        form.setTrackAName(club.getTrackAName());
        form.setTrackADays(nomsDe(club.getTrackADaysSet()));
        form.setTrackBName(club.getTrackBName());
        form.setTrackBDays(nomsDe(club.getTrackBDaysSet()));
        return form;
    }
}
