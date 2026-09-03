package fr.clubsportif.presences.web.form;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class AlertRecipientForm {

    private Long id;

    private Long clubId;

    @NotBlank(message = "Le libelle est obligatoire")
    private String label;

    @Email(message = "Adresse e-mail invalide")
    @NotBlank(message = "L'adresse e-mail est obligatoire")
    private String email;

    private boolean active = true;
}
