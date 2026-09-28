package fr.clubsportif.presences.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

import java.time.Instant;

/**
 * Une ligne du journal d'activite de l'application.
 *
 * <p>Les interactions du jour y sont consignées pour consultation par un
 * administrateur systeme. Le lundi, celles qui ne sont pas une erreur et qui
 * n'ont pas de code HTTP sont effacees ; le reste est conserve.</p>
 *
 * @see fr.clubsportif.presences.service.ActivityLogService
 */
@Entity
@Table(name = "activity_log")
@Getter
@Setter
public class ActivityLog {

    /** Nature de la ligne. */
    public enum Kind {

        /** Action ou navigation normale. */
        INTERACTION("Interaction"),

        /** Erreur technique ou reponse HTTP d'echec. */
        ERREUR("Erreur");

        private final String label;

        Kind(String label) {
            this.label = label;
        }

        public String getLabel() {
            return label;
        }
    }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Kind kind = Kind.INTERACTION;

    /** Vrai si la ligne decrit une erreur (conservee lors de la purge du lundi). */
    @Column(nullable = false)
    private boolean erreur = false;

    @Column(nullable = false, length = 500)
    private String message;

    /**
     * Code HTTP de la reponse, si on a choisi de le conserver.
     * Une valeur non nulle protege la ligne contre la purge du lundi.
     */
    @Column(name = "http_status")
    private Integer httpStatus;

    @Column(name = "http_method", length = 10)
    private String httpMethod;

    @Column(length = 300)
    private String path;

    /** Identifiant du moniteur connecte, sans e-mail ni autre donnee personnelle. */
    @Column(name = "actor_id")
    private Long actorId;

    @Column(name = "actor_role", length = 30)
    private String actorRole;
}
