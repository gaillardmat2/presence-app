package fr.clubsportif.presences.web.form;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

/**
 * Donnees qu'un moniteur modifie sur son propre profil. L'adresse e-mail sert
 * d'identifiant de connexion : elle est modifiable, mais son unicite est
 * verifiee par le controleur.
 */
@Getter
@Setter
public class ProfileForm {

    @NotBlank(message = "Le prenom est obligatoire")
    @Size(max = 80, message = "Le prenom est trop long")
    private String firstName;

    @NotBlank(message = "Le nom est obligatoire")
    @Size(max = 80, message = "Le nom est trop long")
    private String lastName;

    @NotBlank(message = "L'adresse e-mail est obligatoire")
    @Email(message = "Adresse e-mail invalide")
    @Size(max = 180, message = "L'adresse e-mail est trop longue")
    private String email;

    @Size(max = 40, message = "Le numero de telephone est trop long")
    private String phone;

    /**
     * Le compte sur lequel son indemnite de volontariat est versee. Le seul
     * champ de cette fiche que la personne est vraiment la mieux placee pour
     * tenir a jour : c'est son compte, elle est la premiere a savoir qu'il
     * change.
     */
    private String payoutIban;
}
