package fr.clubsportif.presences.repository;

import fr.clubsportif.presences.domain.BeltChange;
import fr.clubsportif.presences.domain.Person;
import fr.clubsportif.presences.domain.Student;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface BeltChangeRepository extends JpaRepository<BeltChange, Long> {

    /** Le plus recent d'abord : c'est le parcours qu'on lit, en remontant. */
    List<BeltChange> findByStudentOrderByChangedAtDesc(Student student);

    /** Le parcours de la personne : commun a toutes ses inscriptions. */
    List<BeltChange> findByPersonOrderByChangedAtDesc(Person person);
}
