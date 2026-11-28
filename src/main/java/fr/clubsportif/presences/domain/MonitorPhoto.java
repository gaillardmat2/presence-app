package fr.clubsportif.presences.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * Photo de profil d'un moniteur, stockee en base.
 *
 * Volontairement dans sa propre table, sans relation JPA vers {@link Monitor} :
 * l'entite Monitor est rechargee a chaque requete par le filtre de securite, et
 * y attacher des octets d'image ferait transiter la photo sur tout le trafic de
 * l'application. Ici, les octets ne sont lus que par la route qui les sert.
 *
 * L'existence d'une photo se lit sur {@code Monitor.photoUpdatedAt}, sans
 * toucher a cette table.
 */
@Entity
@Table(name = "monitor_photo")
public class MonitorPhoto extends ImageStockee {

    /** Identifiant du moniteur : cle primaire partagee. */
    @Id
    @Column(name = "monitor_id")
    private Long monitorId;

    // ----------------------------------------------------------- accesseurs

    public Long getMonitorId() {
        return monitorId;
    }

    public void setMonitorId(Long monitorId) {
        this.monitorId = monitorId;
    }

}
