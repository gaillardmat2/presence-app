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
 * Une ligne du journal de compte d'un moniteur.
 *
 * Les messages flash disparaissent au changement de page. Ce journal, lui,
 * reste consultable : le moniteur retrouve sur son profil ce qui a change, quand,
 * et si c'est lui ou un administrateur qui en est a l'origine.
 *
 * Volontairement sans relation JPA vers {@link Monitor}, comme
 * {@link MonitorPhoto} : l'entite Monitor est rechargee a chaque requete par le
 * filtre de securite, et une collection attachee la ferait grossir d'autant.
 */
@Entity
@Table(name = "account_event")
public class AccountEvent {

    /** Qui est a l'origine du changement. */
    public enum Origin {

        /** Le moniteur lui-meme. */
        SELF("Vous"),

        /** Un administrateur, ou l'application. */
        ADMIN("Administration");

        private final String label;

        Origin(String label) {
            this.label = label;
        }

        public String getLabel() {
            return label;
        }
    }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "monitor_id", nullable = false)
    private Long monitorId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private Origin origin = Origin.SELF;

    @Column(nullable = false, length = 300)
    private String message;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    // ----------------------------------------------------------- accesseurs

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public Long getMonitorId() {
        return monitorId;
    }

    public void setMonitorId(Long monitorId) {
        this.monitorId = monitorId;
    }

    public Origin getOrigin() {
        return origin;
    }

    public void setOrigin(Origin origin) {
        this.origin = origin;
    }

    public String getMessage() {
        return message;
    }

    public void setMessage(String message) {
        this.message = message;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }
}
