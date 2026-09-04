package fr.clubsportif.presences.repository;

import fr.clubsportif.presences.domain.Student;
import fr.clubsportif.presences.domain.StudentAttendance;
import fr.clubsportif.presences.domain.TrainingSession;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface StudentAttendanceRepository extends JpaRepository<StudentAttendance, Long> {

    List<StudentAttendance> findBySession(TrainingSession session);

    Optional<StudentAttendance> findBySessionAndStudent(TrainingSession session, Student student);

    /** Historique d'un eleve, seance la plus recente en premier. */
    List<StudentAttendance> findByStudentOrderBySession_DateDesc(Student student);

    void deleteBySession(TrainingSession session);
}
