package fr.clubsportif.presences.repository;

import fr.clubsportif.presences.domain.Student;
import fr.clubsportif.presences.domain.TrainingGroup;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface StudentRepository extends JpaRepository<Student, Long> {

    List<Student> findByGroupAndActiveTrueOrderByLastNameAscFirstNameAsc(TrainingGroup group);

    List<Student> findByGroupOrderByLastNameAscFirstNameAsc(TrainingGroup group);

    List<Student> findByGroupAndActiveFalseOrderByLastNameAscFirstNameAsc(TrainingGroup group);

    /** Le filtre par groupe de l'administration : les retires aussi, pour pouvoir les reactiver. */
    List<Student> findByGroupIdOrderByLastNameAscFirstNameAsc(Long groupId);

    List<Student> findByGroupIdAndActiveTrueOrderByLastNameAscFirstNameAsc(Long groupId);

    long countByGroupAndActiveTrue(TrainingGroup group);

    /** Eleves actifs d'un club (tous groupes confondus). */
    long countByGroup_Club_IdAndActiveTrue(Long clubId);

    /** Tous les eleves du groupe, desactives compris : c'est la cle etrangere qui compte. */
    long countByGroup(TrainingGroup group);

    @Query("select s from Student s where s.group.club.id = :clubId order by s.lastName asc, s.firstName asc")
    List<Student> findByClubId(@Param("clubId") Long clubId);

    /** Toutes les inscriptions du club, retirees comprises, avec leur groupe. */
    @Query("""
            select s from Student s
              join fetch s.group g
             where g.club.id = :clubId
            """)
    List<Student> inscritsDuClub(@Param("clubId") Long clubId);

    /** Les inscriptions de cette personne comme eleve, tous groupes confondus. */
    List<Student> findByPerson_Id(Long personId);
}
