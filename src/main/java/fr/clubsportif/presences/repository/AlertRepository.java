package fr.clubsportif.presences.repository;

import fr.clubsportif.presences.domain.Alert;
import fr.clubsportif.presences.domain.AlertType;
import fr.clubsportif.presences.domain.Club;
import fr.clubsportif.presences.domain.Monitor;
import fr.clubsportif.presences.domain.Student;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;

public interface AlertRepository extends JpaRepository<Alert, Long> {

    List<Alert> findByTargetMonitorOrderByCreatedAtDesc(Monitor monitor);

    /** Alertes a afficher en pop-up a la prochaine ouverture de l'application. */
    List<Alert> findByTargetMonitorAndPopupDismissedAtIsNullAndResolvedAtIsNullOrderByCreatedAtAsc(Monitor monitor);

    long countByTargetMonitorAndReadAtIsNull(Monitor monitor);

    List<Alert> findByClubOrderByCreatedAtDesc(Club club);

    /** Evite de creer deux fois la meme alerte tant que la premiere n'est pas traitee. */
    boolean existsByStudentAndTypeAndResolvedAtIsNull(Student student, AlertType type);

    List<Alert> findByStudentOrderByCreatedAtDesc(Student student);

    /**
     * Les alertes a montrer en pop-up a ce moniteur.
     *
     * <p>Celles de ses groupes — il encadre avec les autres, et celui qui est
     * sur le tapis doit savoir qu'une famille attend d'etre contactee — plus
     * celles qui lui sont personnellement adressees, comme l'absence d'un
     * moniteur, qui n'ont pas de groupe.</p>
     *
     * <p>Non resolues, et pas encore ecartees <strong>par lui</strong> : le
     * « vu » est individuel, sans quoi le premier qui clique « Plus tard »
     * effacerait l'alerte pour son destinataire.</p>
     */
    @Query("select a from Alert a"
            + " where a.resolvedAt is null"
            + "   and (a.group.id in :groupes or a.targetMonitor.id = :moniteur)"
            + "   and not exists ("
            + "        select 1 from AlertPopupSeen v"
            + "         where v.id.alertId = a.id and v.id.monitorId = :moniteur)"
            + " order by a.createdAt asc")
    List<Alert> popupsPour(@Param("moniteur") Long monitorId,
                           @Param("groupes") Collection<Long> groupIds);

    /** Le compteur de la cloche, sur le meme perimetre que la pop-up. */
    @Query("select count(a) from Alert a"
            + " where a.readAt is null"
            + "   and (a.group.id in :groupes or a.targetMonitor.id = :moniteur)")
    long compterNonLues(@Param("moniteur") Long monitorId,
                        @Param("groupes") Collection<Long> groupIds);

    /** Les alertes de la boite : les siennes et celles de ses groupes. */
    @Query("select a from Alert a"
            + " where a.group.id in :groupes or a.targetMonitor.id = :moniteur"
            + " order by a.createdAt desc")
    List<Alert> boitePour(@Param("moniteur") Long monitorId,
                          @Param("groupes") Collection<Long> groupIds);
}
