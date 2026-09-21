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

    /**
     * Tous ceux qui encadrent ce groupe : par rattachement, ou en plus.
     *
     * <p>C'est la question que pose la feuille d'appel, et celle que pose
     * l'ecran du groupe. La requete au-dessus, qui ne regarde que le
     * rattachement, ne repond plus qu'a « quel est le groupe de cette
     * personne » — une autre question, gardee pour les ecrans qui la posent
     * vraiment.</p>
     *
     * <p>Le {@code left join} est indispensable : une jointure ordinaire sur
     * {@code extraGroups} eliminerait les moniteurs qui n'en ont aucun,
     * c'est-a-dire presque tous.</p>
     */
    @Query("""
            select distinct m from Monitor m
              join m.memberships ms
              left join ms.extraGroups eg
             where ms.group = :group or eg = :group
             order by m.lastName asc, m.firstName asc
            """)
    List<Monitor> findEncadrantsDuGroupe(@Param("group") TrainingGroup group);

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
     * Moniteurs qui n'appartiennent pas a ce club. Sert a accueillir dans un
     * groupe quelqu'un qui encadre deja ailleurs, sans recreer son compte.
     */
    @Query("""
            select m from Monitor m
             where m.archivedAt is null
               and not exists (
                   select ms from ClubMembership ms
                    where ms.monitor = m and ms.club = :club)
             order by m.lastName asc, m.firstName asc
            """)
    // Les comptes archivés n'y figurent pas : ils n'appartiennent plus à aucun
    // club, et sans ce filtre ils seraient justement proposés partout comme
    // « moniteurs d'un autre club » à accueillir.
    List<Monitor> findOutsideClub(@Param("club") Club club);

    List<Monitor> findAllByOrderByLastNameAscFirstNameAsc();

    /** Les comptes rattaches a cette personne. Au plus un, en pratique. */
    List<Monitor> findByPerson_Id(Long personId);

    /** Administrateurs systeme actifs : a prevenir d'une demande de rattachement. */
    List<Monitor> findBySysadminTrueAndEnabledTrueOrderByLastNameAsc();

    /** Le nombre d'administrateurs systeme est plafonne. */
    long countBySysadminTrue();

    /**
     * Combien de moniteurs encadrent ce groupe — rattachement et groupes
     * supplementaires confondus. Sert a refuser la suppression d'un groupe
     * encore tenu par quelqu'un : ne compter que les rattachements aurait laisse
     * supprimer un groupe dont toute l'equipe est arrivee « en plus ».
     */
    @Query("""
            select count(distinct ms) from ClubMembership ms
              left join ms.extraGroups eg
             where ms.group = :group or eg = :group
            """)
    long countByGroup(@Param("group") TrainingGroup group);
}
