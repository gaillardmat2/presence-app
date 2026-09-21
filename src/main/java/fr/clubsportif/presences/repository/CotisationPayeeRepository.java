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

    /** Les paiements d'une saison dans un club, avec leur auteur, en une requete. */
    @Query("""
            select c from CotisationPayee c
              join fetch c.student s
              left join fetch c.markedBy
             where s.group.club.id = :clubId and c.season = :season
            """)
    List<CotisationPayee> duClub(@Param("clubId") Long clubId, @Param("season") int season);
}
