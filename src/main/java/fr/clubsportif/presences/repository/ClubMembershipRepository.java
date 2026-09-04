package fr.clubsportif.presences.repository;

import fr.clubsportif.presences.domain.Club;
import fr.clubsportif.presences.domain.ClubMembership;
import fr.clubsportif.presences.domain.Monitor;
import fr.clubsportif.presences.domain.TrainingGroup;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface ClubMembershipRepository extends JpaRepository<ClubMembership, Long> {

    Optional<ClubMembership> findByMonitorAndClub(Monitor monitor, Club club);

    List<ClubMembership> findByMonitorOrderByClub_NameAsc(Monitor monitor);

    List<ClubMembership> findByClubOrderByMonitor_LastNameAscMonitor_FirstNameAsc(Club club);

    List<ClubMembership> findByGroup(TrainingGroup group);

    long countByGroup(TrainingGroup group);

    void deleteByMonitor(Monitor monitor);
}
