package fr.clubsportif.presences.repository;

import fr.clubsportif.presences.domain.Club;
import fr.clubsportif.presences.domain.ClubMembership;
import fr.clubsportif.presences.domain.Monitor;
import fr.clubsportif.presences.domain.TrainingGroup;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface ClubMembershipRepository extends JpaRepository<ClubMembership, Long> {

    Optional<ClubMembership> findByMonitorAndClub(Monitor monitor, Club club);

    List<ClubMembership> findByMonitorOrderByClub_NameAsc(Monitor monitor);

    List<ClubMembership> findByClubOrderByMonitor_LastNameAscMonitor_FirstNameAsc(Club club);

    /**
     * Appartenances encore en club, moniteur non archive, groupes compris.
     *
     * <p>Le {@code left join} sur les groupes supplementaires est indispensable :
     * une jointure ordinaire eliminerait ceux qui n'en ont aucun. {@code distinct}
     * defait la multiplication qu'il introduit.</p>
     */
    @Query("""
            select distinct ms from ClubMembership ms
              join fetch ms.monitor m
              left join fetch ms.group
              left join fetch ms.extraGroups
             where ms.club.id = :clubId
               and m.archivedAt is null
            """)
    List<ClubMembership> activesDuClub(@Param("clubId") Long clubId);

    List<ClubMembership> findByGroup(TrainingGroup group);

    long countByGroup(TrainingGroup group);

    void deleteByMonitor(Monitor monitor);
}
