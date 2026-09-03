package fr.clubsportif.presences.domain;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.time.Instant;

/**
 * Parametre global, modifiable par le sysadmin uniquement.
 * Cle connue : absence.threshold.weeks (nombre d'absences consecutives
 * declenchant une alerte, 3 par defaut).
 */
@Entity
@Table(name = "system_setting", uniqueConstraints = @UniqueConstraint(name = "uk_setting_key", columnNames = "setting_key"))
@Getter
@Setter
public class SystemSetting {

    public static final String ABSENCE_THRESHOLD_WEEKS = "absence.threshold.weeks";
    public static final String INVITATION_VALIDITY_DAYS = "invitation.validity.days";
    public static final String RESET_VALIDITY_HOURS = "reset.validity.hours";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "setting_key", nullable = false, length = 120)
    private String key;

    @Column(name = "setting_value", nullable = false, length = 400)
    private String value;

    @Column(length = 300)
    private String description;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt = Instant.now();
}
