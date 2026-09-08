package fr.clubsportif.presences.repository;

import fr.clubsportif.presences.domain.Monitor;
import fr.clubsportif.presences.domain.MonitorAttendance;
import fr.clubsportif.presences.domain.TrainingSession;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface MonitorAttendanceRepository extends JpaRepository<MonitorAttendance, Long> {

    List<MonitorAttendance> findBySession(TrainingSession session);

    Optional<MonitorAttendance> findBySessionAndMonitor(TrainingSession session, Monitor monitor);

    List<MonitorAttendance> findByMonitorAndSession_DateBetweenOrderBySession_DateAsc(
            Monitor monitor, LocalDate from, LocalDate to);

    List<MonitorAttendance> findByMonitorOrderBySession_DateDesc(Monitor monitor);

    /**
     * Les prestations d'une periode, pour les clubs donnes.
     *
     * <p>Triees comme on les relit avant une paie : par moniteur, puis par
     * date. Un tri par date d'abord obligerait a chercher la meme personne dans
     * quinze lignes eparpillees pour verifier son total.</p>
     */
    @Query("""
            select a from MonitorAttendance a
             where a.session.group.club.id in :clubIds
               and a.session.date >= :debut and a.session.date <= :fin
             order by a.monitor.lastName asc, a.monitor.firstName asc,
                      a.session.date asc, a.session.group.name asc
            """)
    List<MonitorAttendance> deLaPeriode(@Param("clubIds") Collection<Long> clubIds,
                                        @Param("debut") LocalDate debut,
                                        @Param("fin") LocalDate fin);
}
