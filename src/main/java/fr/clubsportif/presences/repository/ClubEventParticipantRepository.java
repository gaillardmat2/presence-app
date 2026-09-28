package fr.clubsportif.presences.repository;

import fr.clubsportif.presences.domain.ClubEventParticipant;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface ClubEventParticipantRepository extends JpaRepository<ClubEventParticipant, Long> {

    List<ClubEventParticipant> findByEvent_Id(Long eventId);

    Optional<ClubEventParticipant> findByEvent_IdAndStudent_Id(Long eventId, Long studentId);
}
