package fr.clubsportif.presences.repository;

import fr.clubsportif.presences.domain.AlertRecipient;
import fr.clubsportif.presences.domain.Club;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface AlertRecipientRepository extends JpaRepository<AlertRecipient, Long> {

    List<AlertRecipient> findByClubOrderByLabelAsc(Club club);

    List<AlertRecipient> findByClubAndActiveTrue(Club club);
}
