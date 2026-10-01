package fr.clubsportif.presences.repository;

import fr.clubsportif.presences.domain.CotisationPayee;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface CotisationPayeeRepository extends JpaRepository<CotisationPayee, Long> {

    Optional<CotisationPayee> findByStudent_IdAndSeason(Long studentId, int season);

    List<CotisationPayee> findByStudent_Id(Long studentId);

    List<CotisationPayee> findByPerson_IdAndClub_Id(Long personId, Long clubId);

    @Query("""
            select c from CotisationPayee c
             where c.person.id = :personId
               and c.club.id = :clubId
               and c.season = :season
            """)
    List<CotisationPayee> deLaPersonne(@Param("personId") Long personId,
                                       @Param("clubId") Long clubId,
                                       @Param("season") int season);

    /**
     * Les paiements d'une saison rattaches a une fiche eleve.
     *
     * <p>L'export des eleves ne connait que les inscriptions. Un paiement sans
     * eleve — un moniteur — n'y a pas sa place, d'ou la jointure interne.</p>
     */
    @Query("""
            select c from CotisationPayee c
              join fetch c.student s
              left join fetch c.markedBy
             where s.group.club.id = :clubId and c.season = :season
            """)
    List<CotisationPayee> duClub(@Param("clubId") Long clubId, @Param("season") int season);

    /**
     * Tous les paiements de la saison pour ce club, fiches eleve ou non.
     *
     * <p>Le club est porte par la ligne depuis {@code V46}. Les lignes d'avant,
     * ou une base de developpement qui n'a pas rejoue la migration, n'ont que
     * l'eleve : la seconde branche les retrouve quand meme.</p>
     */
    @Query("""
            select distinct c from CotisationPayee c
              left join fetch c.student s
              left join fetch s.group g
              left join fetch g.club clubEleve
              left join fetch c.person
              left join fetch c.markedBy
              left join fetch c.club club
             where c.season = :season
               and (club.id = :clubId or clubEleve.id = :clubId)
            """)
    List<CotisationPayee> deLaSaison(@Param("clubId") Long clubId, @Param("season") int season);
}
