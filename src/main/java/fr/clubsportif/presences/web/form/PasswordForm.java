package fr.clubsportif.presences.web.form;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Choix ou reinitialisation d'un mot de passe. */
public class PasswordForm {

    @NotBlank(message = "Le mot de passe est obligatoire")
    @Size(min = 10, message = "Le mot de passe doit contenir au moins 10 caracteres")
    private String password;

    @NotBlank(message = "La confirmation est obligatoire")
    private String confirmation;

    public boolean matches() {
        return password != null && password.equals(confirmation);
    }

    // ----------------------------------------------------------- accesseurs

    public String getPassword() {
        return password;
    }

    public void setPassword(String password) {
        this.password = password;
    }

    public String getConfirmation() {
        return confirmation;
    }

    public void setConfirmation(String confirmation) {
        this.confirmation = confirmation;
    }
}
