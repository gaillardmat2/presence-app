package fr.clubsportif.presences.repository;

import fr.clubsportif.presences.domain.Club;
import fr.clubsportif.presences.domain.Monitor;
import fr.clubsportif.presences.domain.Role;
import fr.clubsportif.presences.domain.TrainingGroup;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface MonitorRepository extends JpaRepository<Monitor, Long> {

    Optional<Monitor> findByEmailIgnoreCase(String email);

    boolean existsByEmailIgnoreCase(String email);

    List<Monitor> findByGroupOrderByLastNameAscFirstNameAsc(TrainingGroup group);

    List<Monitor> findByGroupIdOrderByLastNameAscFirstNameAsc(Long groupId);

    List<Monitor> findByClubOrderByLastNameAscFirstNameAsc(Club club);

    List<Monitor> findByClubAndRoleInOrderByLastNameAsc(Club club, List<Role> roles);

    /** Moniteurs du club qui ne sont pas encore administrateurs : liste du menu deroulant. */
    List<Monitor> findByClubAndRoleOrderByLastNameAscFirstNameAsc(Club club, Role role);

    List<Monitor> findAllByOrderByLastNameAscFirstNameAsc();

    /** Administrateurs a prevenir d'une demande de rattachement. */
    List<Monitor> findByRoleAndEnabledTrueOrderByLastNameAsc(Role role);

    long countByGroup(TrainingGroup group);
}
