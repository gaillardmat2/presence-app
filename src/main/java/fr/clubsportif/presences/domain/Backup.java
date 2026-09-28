package fr.clubsportif.presences.domain;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.time.Instant;

/**
 * Une sauvegarde de l'application : l'etat des donnees metier a un instant.
 *
 * Le contenu est du JSON compresse en gzip. Il est stocke en {@code bytea},
 * comme les photos de profil, et <strong>sans {@code @Lob}</strong> : cette
 * annotation ferait attendre un {@code oid} a Hibernate, et la validation du
 * schema echouerait au demarrage.
 */
@Entity
@Table(name = "backup")
@Getter
@Setter
public class Backup {

    /** Ce qui a declenche la sauvegarde. */
    public enum Origin {

        /** Tache hebdomadaire. */
        WEEKLY("Hebdomadaire"),

        /** Demandee par un administrateur systeme. */
        MANUAL("Manuelle"),

        /** Prise juste avant un effacement, comme filet. */
        BEFORE_DELETION("Avant effacement"),

        /**
         * Televersee par un administrateur systeme.
         *
         * <p>C'est le chemin du retour : une archive telechargee avant la
         * suppression d'un club — ou avant une remise a zero — revient dans la
         * base par ce biais, et se restaure ensuite comme n'importe quelle
         * sauvegarde. Sans lui, un fichier telecharge n'etait qu'un souvenir.</p>
         */
        IMPORTED("Importée");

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

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Origin origin = Origin.MANUAL;

    @Column(nullable = false, length = 200)
    private String label;

    /** JSON gzippe. Voir la note sur bytea en tete de classe. */
    @Column(nullable = false)
    private byte[] content;

    /** Nombre de lignes reprises, toutes tables confondues. */
    @Column(name = "row_count", nullable = false)
    private int rowCount;

    /** Taille du JSON non compresse, pour donner un ordre de grandeur lisible. */
    @Column(name = "size_bytes", nullable = false)
    private int sizeBytes;

    /**
     * Auteur, sous forme de texte : un compte peut disparaitre, la trace de la
     * sauvegarde doit lui survivre.
     */
    @Column(name = "created_by", length = 160)
    private String createdBy;

    /** Taille compressee, telle qu'elle occupe la base. */
    public int getStoredBytes() {
        return content == null ? 0 : content.length;
    }
}
