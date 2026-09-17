package fr.clubsportif.presences.repository;

import fr.clubsportif.presences.domain.Club;
import fr.clubsportif.presences.domain.CoursCleFinale;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface CoursCleFinaleRepository extends JpaRepository<CoursCleFinale, Long> {

    List<CoursCleFinale> findByClubOrderByNomAsc(Club club);

    List<CoursCleFinale> findByClubAndActifTrueOrderByNomAsc(Club club);
}
