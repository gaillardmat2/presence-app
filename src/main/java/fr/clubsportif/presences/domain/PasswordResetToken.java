package fr.clubsportif.presences.domain;

import jakarta.persistence.*;

/** Jeton de reinitialisation de mot de passe, valable une seule fois. */
@Entity
@Table(name = "password_reset_token", uniqueConstraints = @UniqueConstraint(name = "uk_reset_token", columnNames = "token"))
public class PasswordResetToken extends JetonAUsageUnique {

    // Tous les champs et leurs accesseurs sont dans JetonAUsageUnique : cette classe
    // ne fait que nommer sa table.
}
