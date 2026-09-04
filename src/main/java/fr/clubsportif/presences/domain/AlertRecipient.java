package fr.clubsportif.presences.domain;

import jakarta.persistence.*;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import lombok.Getter;
import lombok.Setter;

import java.time.Instant;

/**
 * Adresse e-mail prevenue, en plus du responsable de groupe, quand un eleve
 * declenche une alerte d'absences repetees. Definie dans l'administration.
 */
@Entity
@Table(name = "alert_recipient")
@Getter
@Setter
public class AlertRecipient {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "club_id", nullable = false)
    private Club club;

    @NotBlank(message = "Le libelle est obligatoire")
    @Column(nullable = false, length = 120)
    private String label;

    @Email(message = "Adresse e-mail invalide")
    @NotBlank(message = "L'adresse e-mail est obligatoire")
    @Column(nullable = false, length = 180)
    private String email;

    @Column(nullable = false)
    private boolean active = true;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();
}
