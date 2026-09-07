package fr.clubsportif.presences.repository;

import fr.clubsportif.presences.domain.Monitor;
import fr.clubsportif.presences.domain.PassStatus;
import fr.clubsportif.presences.domain.TrainingGroup;
import fr.clubsportif.presences.domain.WeekdayPass;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface WeekdayPassRepository extends JpaRepository<WeekdayPass, Long> {

    Optional<WeekdayPass> findByMonitorAndGroupAndSessionDate(
            Monitor monitor, TrainingGroup group, LocalDate sessionDate);

    List<WeekdayPass> findByMonitorOrderBySessionDateDesc(Monitor monitor);

    /** Les demandes en attente d'un club : ce qu'un administrateur doit trancher. */
    @Query("""
            select p from WeekdayPass p
             where p.group.club.id = :clubId and p.status = :status
             order by p.sessionDate asc
            """)
    List<WeekdayPass> findByClubAndStatus(@Param("clubId") Long clubId,
                                          @Param("status") PassStatus status);

    /** Les seances qu'un moniteur a le droit d'ouvrir dans ce groupe. */
    @Query("""
            select p.sessionDate from WeekdayPass p
             where p.monitor = :monitor and p.group = :group and p.status = 'ACCORDE'
            """)
    List<LocalDate> grantedDates(@Param("monitor") Monitor monitor,
                                 @Param("group") TrainingGroup group);
}
