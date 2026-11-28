package fr.clubsportif.presences.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import java.io.Serializable;
import java.time.Instant;
import java.util.Objects;

/**
 * « Cette personne-la a vu cette alerte-la. »
 *
 * <h2>Pourquoi une table et non une colonne</h2>
 * {@code alert.popup_dismissed_at} est une colonne pour toute l'alerte. Elle
 * suffisait tant que l'alerte n'avait qu'un lecteur — son destinataire. Depuis
 * que la pop-up s'ouvre a toute l'equipe du groupe, le premier qui clique
 * « Plus tard » la ferait disparaitre pour le responsable aussi, c'est-a-dire
 * pour celui a qui elle etait adressee. Chacun a donc son propre vu.
 *
 * <p>Volontairement sans relation JPA vers {@link Alert} ni {@link Monitor} :
 * cette table est lue par une requete de comptage a chaque page, et n'a besoin
 * que de deux identifiants.</p>
 */
@Entity
@Table(name = "alert_popup_seen")
public class AlertPopupSeen {

    @EmbeddedId
    private Id id = new Id();

    @Column(name = "seen_at", nullable = false)
    private Instant seenAt = Instant.now();

    public AlertPopupSeen() {
    }

    public AlertPopupSeen(Long alertId, Long monitorId) {
        this.id = new Id(alertId, monitorId);
        this.seenAt = Instant.now();
    }

    /** La cle : une alerte, une personne. */
    @Embeddable
    public static class Id implements Serializable {

        @Column(name = "alert_id", nullable = false)
        private Long alertId;

        @Column(name = "monitor_id", nullable = false)
        private Long monitorId;

        public Id() {
        }

        public Id(Long alertId, Long monitorId) {
            this.alertId = alertId;
            this.monitorId = monitorId;
        }

        @Override
        public boolean equals(Object autre) {
            if (this == autre) {
                return true;
            }
            if (!(autre instanceof Id id)) {
                return false;
            }
            return Objects.equals(alertId, id.alertId) && Objects.equals(monitorId, id.monitorId);
        }

        @Override
        public int hashCode() {
            return Objects.hash(alertId, monitorId);
        }

        // ----------------------------------------------------------- accesseurs

        public Long getAlertId() {
            return alertId;
        }

        public void setAlertId(Long alertId) {
            this.alertId = alertId;
        }

        public Long getMonitorId() {
            return monitorId;
        }

        public void setMonitorId(Long monitorId) {
            this.monitorId = monitorId;
        }
    }

    // ----------------------------------------------------------- accesseurs

    public Id getId() {
        return id;
    }

    public void setId(Id id) {
        this.id = id;
    }

    public Instant getSeenAt() {
        return seenAt;
    }

    public void setSeenAt(Instant seenAt) {
        this.seenAt = seenAt;
    }
}
