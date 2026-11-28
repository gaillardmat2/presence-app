package fr.clubsportif.presences.repository;

import fr.clubsportif.presences.domain.FichierJoint;
import fr.clubsportif.presences.domain.CashDocument;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;

public interface CashDocumentRepository extends JpaRepository<CashDocument, Long> {

    /**
     * Les pieces d'un mouvement, <strong>sans leurs octets</strong>.
     *
     * <p>La liste sert a afficher des noms et des tailles. Charger l'entite
     * entiere ferait remonter toutes les factures d'un mouvement a chaque
     * ouverture de sa fiche, pour n'en montrer que les noms. Les octets se
     * lisent par {@code findById}, sur la seule route qui les sert.</p>
     *
     * <p>C'est une projection Spring Data et non une expression
     * {@code new ...} en JPQL : nommer une classe imbriquee dans une requete
     * demande sa forme binaire, avec un {@code $}, qui marche jusqu'au jour ou
     * elle ne marche plus. Ici il n'y a pas de requete a ecrire.</p>
     */
    List<Resume> findByEntryIdOrderByUploadedAtAscIdAsc(Long entryId);

    long countByEntryId(Long entryId);

    /**
     * Les mouvements d'un exercice qui portent au moins une piece.
     *
     * <p>Une requete pour tout le livre, plutot qu'un comptage par ligne : le
     * livre affiche cent lignes, et cent requetes pour dessiner cent trombones
     * seraient cent de trop.</p>
     */
    @Query("select distinct d.entry.id from CashDocument d"
            + " where d.entry.club.id = :clubId"
            + " and d.entry.entryDate >= :debut and d.entry.entryDate <= :fin")
    List<Long> entryIdsWithDocument(@Param("clubId") Long clubId,
                                    @Param("debut") LocalDate debut,
                                    @Param("fin") LocalDate fin);

    /** Une piece telle qu'on la liste : de quoi la nommer et l'ouvrir, rien de plus. */
    interface Resume {

        Long getId();

        String getFileName();

        String getContentType();

        long getSizeBytes();

        /** Une image s'affiche dans la page ; un PDF s'ouvre a cote. */
        default boolean isImage() {
            return FichierJoint.estImage(getContentType());
        }

        default boolean isPdf() {
            return FichierJoint.estPdf(getContentType());
        }

        /** « 248 Ko », « 1,4 Mo » : le calcul est ecrit dans FichierJoint. */
        default String getSizeLabel() {
            return FichierJoint.tailleLisible(getSizeBytes());
        }
    }
}
