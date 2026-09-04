package fr.clubsportif.presences.repository;

import fr.clubsportif.presences.domain.Club;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface ClubRepository extends JpaRepository<Club, Long> {

    List<Club> findAllByOrderByNameAsc();

    List<Club> findByActiveTrueOrderByNameAsc();

    boolean existsByNameIgnoreCase(String name);
}
