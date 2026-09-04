package fr.clubsportif.presences.domain;

import jakarta.persistence.Basic;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.Lob;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

import java.time.Instant;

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
@Getter
@Setter
public class MonitorPhoto {

    /** Identifiant du moniteur : cle primaire partagee. */
    @Id
    @Column(name = "monitor_id")
    private Long monitorId;

    @Column(name = "content_type", nullable = false, length = 60)
    private String contentType;

    @Lob
    @Basic(fetch = FetchType.LAZY)
    @Column(name = "data", nullable = false)
    private byte[] data;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt = Instant.now();
}
