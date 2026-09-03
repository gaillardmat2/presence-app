package fr.clubsportif.presences.repository;

import fr.clubsportif.presences.domain.Alert;
import fr.clubsportif.presences.domain.AlertType;
import fr.clubsportif.presences.domain.Club;
import fr.clubsportif.presences.domain.Monitor;
import fr.clubsportif.presences.domain.Student;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface AlertRepository extends JpaRepository<Alert, Long> {

    List<Alert> findByTargetMonitorOrderByCreatedAtDesc(Monitor monitor);

    /** Alertes a afficher en pop-up a la prochaine ouverture de l'application. */
    List<Alert> findByTargetMonitorAndPopupDismissedAtIsNullAndResolvedAtIsNullOrderByCreatedAtAsc(Monitor monitor);

    long countByTargetMonitorAndReadAtIsNull(Monitor monitor);

    List<Alert> findByClubOrderByCreatedAtDesc(Club club);

    /** Evite de creer deux fois la meme alerte tant que la premiere n'est pas traitee. */
    boolean existsByStudentAndTypeAndResolvedAtIsNull(Student student, AlertType type);

    List<Alert> findByStudentOrderByCreatedAtDesc(Student student);
}
