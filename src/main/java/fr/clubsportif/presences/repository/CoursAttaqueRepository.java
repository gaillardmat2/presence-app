package fr.clubsportif.presences.repository;

import fr.clubsportif.presences.domain.Club;
import fr.clubsportif.presences.domain.CoursAttaque;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

/** Les attaques d'un club, dans l'ordre alphabetique : c'est une liste de choix. */
public interface CoursAttaqueRepository extends JpaRepository<CoursAttaque, Long> {

    List<CoursAttaque> findByClubOrderByNomAsc(Club club);

    List<CoursAttaque> findByClubAndActifTrueOrderByNomAsc(Club club);

    /** Ce club a-t-il un programme technique ? Interroge avant toute suppression de club. */
    long countByClub(Club club);
}
