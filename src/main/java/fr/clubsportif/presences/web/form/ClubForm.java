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

    public static ClubForm of(Club club) {
        ClubForm form = new ClubForm();
        form.setId(club.getId());
        form.setName(club.getName());
        form.setCity(club.getCity());
        form.setContactEmail(club.getContactEmail());
        form.setAbsenceThresholdWeeks(club.getAbsenceThresholdWeeks());
        form.setActive(club.isActive());
        return form;
    }
}
