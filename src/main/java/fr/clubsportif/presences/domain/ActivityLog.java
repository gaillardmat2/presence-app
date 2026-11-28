package fr.clubsportif.presences.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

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

    // ----------------------------------------------------------- accesseurs

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }

    public Kind getKind() {
        return kind;
    }

    public void setKind(Kind kind) {
        this.kind = kind;
    }

    public boolean isErreur() {
        return erreur;
    }

    public void setErreur(boolean erreur) {
        this.erreur = erreur;
    }

    public String getMessage() {
        return message;
    }

    public void setMessage(String message) {
        this.message = message;
    }

    public Integer getHttpStatus() {
        return httpStatus;
    }

    public void setHttpStatus(Integer httpStatus) {
        this.httpStatus = httpStatus;
    }

    public String getHttpMethod() {
        return httpMethod;
    }

    public void setHttpMethod(String httpMethod) {
        this.httpMethod = httpMethod;
    }

    public String getPath() {
        return path;
    }

    public void setPath(String path) {
        this.path = path;
    }

    public Long getActorId() {
        return actorId;
    }

    public void setActorId(Long actorId) {
        this.actorId = actorId;
    }

    public String getActorRole() {
        return actorRole;
    }

    public void setActorRole(String actorRole) {
        this.actorRole = actorRole;
    }
}
