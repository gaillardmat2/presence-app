package fr.clubsportif.presences.repository;

import fr.clubsportif.presences.domain.ClubEvent;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDate;
import java.util.List;

public interface ClubEventRepository extends JpaRepository<ClubEvent, Long> {

    List<ClubEvent> findByClub_IdOrderByEventDateDesc(Long clubId);

    long countByClub_Id(Long clubId);

    List<ClubEvent> findByClub_IdInOrderByEventDateDesc(List<Long> clubIds);

    List<ClubEvent> findByClub_IdAndEventDateBetweenOrderByEventDateAsc(
            Long clubId, LocalDate du, LocalDate au);
}
