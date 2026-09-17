package fr.clubsportif.presences.repository;

import fr.clubsportif.presences.domain.CoursSeance;
import fr.clubsportif.presences.domain.TrainingGroup;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface CoursSeanceRepository extends JpaRepository<CoursSeance, Long> {

    Optional<CoursSeance> findByGroupAndDate(TrainingGroup group, LocalDate date);

    /** Ce groupe a-t-il des cours ? Interroge avant toute suppression de groupe. */
    long countByGroup(TrainingGroup group);

    /**
     * Une seance avec tout ce que sa fiche affiche, en une requete.
     *
     * <h2>Pourquoi elle rend une liste</h2>
     * Une jointure sur une collection produit une ligne par enfant. Hibernate 6
     * dedoublonne les entites, mais ne pas en dependre coute une ligne de code
     * et evite un {@code NonUniqueResultException} le jour ou ce comportement
     * change. L'appelant prend la premiere.
     */
    @Query("""
            select s from CoursSeance s
              join fetch s.group g
              left join fetch s.lignes l
             where s.id = :id
            """)
    List<CoursSeance> avecLignes(@Param("id") Long id);

    List<CoursSeance> findByGroupAndDateBetweenOrderByDateAsc(TrainingGroup group,
                                                              LocalDate debut, LocalDate fin);

    /** Les seances a venir d'un groupe : celles que la regeneration peut refaire. */
    List<CoursSeance> findByGroupAndDateGreaterThanEqualOrderByDateAsc(TrainingGroup group,
                                                                       LocalDate depuis);

    /** Le calendrier d'un club sur une periode, tous groupes confondus. */
    @Query("""
            select s from CoursSeance s
              join fetch s.group g
             where g.club.id = :clubId
               and s.date >= :debut and s.date <= :fin
             order by s.date asc, g.name asc
            """)
    List<CoursSeance> duClubEntre(@Param("clubId") Long clubId,
                                  @Param("debut") LocalDate debut,
                                  @Param("fin") LocalDate fin);

    /**
     * Les retours ecrits sur ce groupe, <strong>le dernier ecrit d'abord</strong>.
     *
     * <h2>Pourquoi la date d'ecriture, et non celle de la seance</h2>
     * Parce qu'on rattrape. Un moniteur qui note lundi une remarque sur le cours
     * du 3 novembre vient de dire quelque chose ; trier par date de seance aurait
     * fait gagner le retour du 10 decembre, ecrit avant, et sa consigne aurait
     * ete appliquee a la place — pendant que l'ecran confirmait la nouvelle.
     */
    @Query("""
            select s from CoursSeance s
             where s.group = :group
               and s.commentaire is not null and s.commentaire <> ''
             order by s.commentaireAt desc nulls last, s.date desc
            """)
    List<CoursSeance> retoursDuGroupe(@Param("group") TrainingGroup group);
}
