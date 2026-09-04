package fr.clubsportif.presences.domain;

import jakarta.persistence.*;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import lombok.Getter;
import lombok.Setter;

import java.time.Instant;

/**
 * Un moniteur. C'est le seul type de compte pouvant se connecter.
 * Un moniteur n'appartient qu'a un seul groupe (regle metier v1).
 */
@Entity
@Table(name = "monitor", uniqueConstraints = @UniqueConstraint(name = "uk_monitor_email", columnNames = "email"))
@Getter
@Setter
public class Monitor {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "club_id", nullable = false)
    private Club club;

    /** Groupe unique du moniteur. Null pour un administrateur sans groupe. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "group_id")
    private TrainingGroup group;

    @NotBlank(message = "Le prenom est obligatoire")
    @Column(name = "first_name", nullable = false, length = 80)
    private String firstName;

    @NotBlank(message = "Le nom est obligatoire")
    @Column(name = "last_name", nullable = false, length = 80)
    private String lastName;

    @Email(message = "Adresse e-mail invalide")
    @NotBlank(message = "L'adresse e-mail est obligatoire")
    @Column(nullable = false, length = 180)
    private String email;

    @Column(length = 40)
    private String phone;

    /** Null tant que le moniteur n'a pas suivi son lien d'inscription. */
    @Column(name = "password_hash", length = 100)
    private String passwordHash;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Role role = Role.MONITOR;

    @Column(nullable = false)
    private boolean enabled = true;

    /**
     * Designation accordee par un administrateur : ce moniteur consulte les
     * statistiques de tous les groupes du club, sans pour autant disposer des
     * droits d'administration.
     */
    @Column(name = "stats_all_groups", nullable = false)
    private boolean statsAllGroups = false;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    @Column(name = "last_login_at")
    private Instant lastLoginAt;

    /**
     * Date de la derniere photo de profil deposee, ou null si le moniteur n'en a
     * pas. Permet de savoir qu'une photo existe, et d'en versionner l'URL, sans
     * jamais charger les octets stockes dans {@code monitor_photo}.
     */
    @Column(name = "photo_updated_at")
    private Instant photoUpdatedAt;

    /**
     * Derniere ouverture de l'ecran des notifications. Tout evenement de compte
     * posterieur est considere comme non lu, et compte dans la pastille de la
     * cloche. Null tant que le moniteur n'a jamais ouvert l'ecran : tout est
     * alors nouveau.
     */
    @Column(name = "notifications_seen_at")
    private Instant notificationsSeenAt;

    public String getFullName() {
        return firstName + " " + lastName;
    }

    public String getInitials() {
        String a = firstName == null || firstName.isBlank() ? "" : firstName.substring(0, 1);
        String b = lastName == null || lastName.isBlank() ? "" : lastName.substring(0, 1);
        return (a + b).toUpperCase();
    }

    /** Une photo de profil a ete deposee. */
    public boolean hasPhoto() {
        return photoUpdatedAt != null;
    }

    /** Le compte a ete active (lien d'inscription utilise). */
    public boolean isRegistered() {
        return passwordHash != null && !passwordHash.isBlank();
    }

    public boolean isAdmin() {
        return role != null && role.isAdmin();
    }

    /** Responsable du groupe auquel il appartient. */
    public boolean isGroupResponsible() {
        return group != null
                && group.getResponsibleMonitor() != null
                && group.getResponsibleMonitor().getId() != null
                && group.getResponsibleMonitor().getId().equals(id);
    }
}
