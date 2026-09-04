package fr.clubsportif.presences.repository;

import fr.clubsportif.presences.domain.Monitor;
import fr.clubsportif.presences.domain.MonitorAttendance;
import fr.clubsportif.presences.domain.TrainingSession;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface MonitorAttendanceRepository extends JpaRepository<MonitorAttendance, Long> {

    List<MonitorAttendance> findBySession(TrainingSession session);

    Optional<MonitorAttendance> findBySessionAndMonitor(TrainingSession session, Monitor monitor);

    List<MonitorAttendance> findByMonitorAndSession_DateBetweenOrderBySession_DateAsc(
            Monitor monitor, LocalDate from, LocalDate to);

    List<MonitorAttendance> findByMonitorOrderBySession_DateDesc(Monitor monitor);
}
