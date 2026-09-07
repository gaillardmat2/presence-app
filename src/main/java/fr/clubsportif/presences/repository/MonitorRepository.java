package fr.clubsportif.presences.repository;

import fr.clubsportif.presences.domain.Club;
import fr.clubsportif.presences.domain.Monitor;
import fr.clubsportif.presences.domain.Role;
import fr.clubsportif.presences.domain.TrainingGroup;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

/**
 * Le rattachement d'un moniteur vit desormais dans {@code ClubMembership}. Les
 * recherches par club, par groupe ou par role passent donc par une jointure ;
 * les noms de methodes sont conserves pour que les appelants n'aient pas a
 * connaitre ce detail.
 */
public interface MonitorRepository extends JpaRepository<Monitor, Long> {

    Optional<Monitor> findByEmailIgnoreCase(String email);

    boolean existsByEmailIgnoreCase(String email);

    @Query("""
            select distinct m from Monitor m
              join m.memberships ms
             where ms.group = :group
             order by m.lastName asc, m.firstName asc
            """)
    List<Monitor> findByGroupOrderByLastNameAscFirstNameAsc(@Param("group") TrainingGroup group);

    @Query("""
            select distinct m from Monitor m
              join m.memberships ms
             where ms.group.id = :groupId
             order by m.lastName asc, m.firstName asc
            """)
    List<Monitor> findByGroupIdOrderByLastNameAscFirstNameAsc(@Param("groupId") Long groupId);

    @Query("""
            select distinct m from Monitor m
              join m.memberships ms
             where ms.club = :club
             order by m.lastName asc, m.firstName asc
            """)
    List<Monitor> findByClubOrderByLastNameAscFirstNameAsc(@Param("club") Club club);

    /**
     * Administrateurs du club. Les administrateurs systeme en font partie : ils
     * administrent tous les clubs, y compris celui-ci.
     */
    @Query("""
            select distinct m from Monitor m
              join m.memberships ms
             where ms.club = :club and (ms.role in :roles or m.sysadmin = true)
             order by m.lastName asc
            """)
    List<Monitor> findByClubAndRoleInOrderByLastNameAsc(@Param("club") Club club,
                                                        @Param("roles") List<Role> roles);

    /**
     * Moniteurs du club a qui l'on peut encore accorder l'administration : ceux
     * qui y sont simples moniteurs et ne sont pas administrateurs systeme.
     */
    @Query("""
            select distinct m from Monitor m
              join m.memberships ms
             where ms.club = :club and ms.role = :role and m.sysadmin = false
             order by m.lastName asc, m.firstName asc
            """)
    List<Monitor> findByClubAndRoleOrderByLastNameAscFirstNameAsc(@Param("club") Club club,
                                                                  @Param("role") Role role);

    /**
     * Moniteurs du club qui n'encadrent encore aucun groupe : la liste proposee
     * pour completer un groupe.
     */
    @Query("""
            select distinct m from Monitor m
              join m.memberships ms
             where ms.club = :club and ms.group is null
             order by m.lastName asc, m.firstName asc
            """)
    List<Monitor> findUnassignedInClub(@Param("club") Club club);

    /**
     * Moniteurs qui n'appartiennent pas a ce club. Sert a accueillir dans un
     * groupe quelqu'un qui encadre deja ailleurs, sans recreer son compte.
     */
    @Query("""
            select m from Monitor m
             where not exists (
                   select ms from ClubMembership ms
                    where ms.monitor = m and ms.club = :club)
             order by m.lastName asc, m.firstName asc
            """)
    List<Monitor> findOutsideClub(@Param("club") Club club);

    List<Monitor> findAllByOrderByLastNameAscFirstNameAsc();

    /** Les comptes rattaches a cette personne. Au plus un, en pratique. */
    List<Monitor> findByPerson_Id(Long personId);

    /** Administrateurs systeme actifs : a prevenir d'une demande de rattachement. */
    List<Monitor> findBySysadminTrueAndEnabledTrueOrderByLastNameAsc();

    /** Le nombre d'administrateurs systeme est plafonne. */
    long countBySysadminTrue();

    @Query("select count(ms) from ClubMembership ms where ms.group = :group")
    long countByGroup(@Param("group") TrainingGroup group);
}
