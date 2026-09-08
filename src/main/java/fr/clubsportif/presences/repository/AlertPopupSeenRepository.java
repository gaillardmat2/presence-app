package fr.clubsportif.presences.repository;

import fr.clubsportif.presences.domain.AlertPopupSeen;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AlertPopupSeenRepository extends JpaRepository<AlertPopupSeen, AlertPopupSeen.Id> {
}
