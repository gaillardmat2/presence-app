package fr.clubsportif.presences.repository;

import fr.clubsportif.presences.domain.Club;
import fr.clubsportif.presences.domain.CoursAttaque;
import fr.clubsportif.presences.domain.CoursTechnique;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface CoursTechniqueRepository extends JpaRepository<CoursTechnique, Long> {

    /**
     * Tout le catalogue d'un club, en une requete.
     *
     * <p>{@code left join fetch} sur les cles finales : sans lui, afficher
     * soixante defenses en declenchait soixante de plus. {@code distinct} parce
     * qu'une jointure sur une collection duplique la ligne mere autant de fois
     * qu'elle a d'enfants.</p>
     */
    @Query("""
            select distinct t from CoursTechnique t
              join fetch t.attaque
              left join fetch t.clesFinales
             where t.club = :club
             order by t.niveau asc, t.nom asc
            """)
    List<CoursTechnique> duClub(@Param("club") Club club);

    List<CoursTechnique> findByAttaque(CoursAttaque attaque);

    long countByClub(Club club);
}
