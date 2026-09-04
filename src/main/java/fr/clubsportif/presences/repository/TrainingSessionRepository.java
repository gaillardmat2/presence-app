package fr.clubsportif.presences.repository;

import fr.clubsportif.presences.domain.TrainingGroup;
import fr.clubsportif.presences.domain.TrainingSession;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface TrainingSessionRepository extends JpaRepository<TrainingSession, Long> {

    Optional<TrainingSession> findByGroupAndDate(TrainingGroup group, LocalDate date);

    List<TrainingSession> findByGroupOrderByDateDesc(TrainingGroup group);

    List<TrainingSession> findByGroupAndDateBetweenOrderByDateAsc(TrainingGroup group, LocalDate from, LocalDate to);

    List<TrainingSession> findByDateOrderByGroupAsc(LocalDate date);

    List<TrainingSession> findByDate(LocalDate date);
}
