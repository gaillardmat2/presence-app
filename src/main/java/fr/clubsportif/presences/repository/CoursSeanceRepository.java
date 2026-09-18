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
     * [identifiant d'attaque, nombre de cours] <strong>apres</strong> ce jour.
     *
     * <h2>Ou passe la frontiere, et pourquoi elle est stricte</h2>
     * Le cours d'aujourd'hui compte parmi les cours DONNES, jamais parmi ceux a
     * venir. Il a peut-etre eu lieu ce soir, et le moniteur ecrira son retour
     * dans la soiree — la generation applique deja cette regle et ne reecrit
     * jamais la seance du jour. Avec une frontiere large ({@code >=}), retirer
     * une cle finale a 22 h effacait le cours donne trois heures plus tot et en
     * composait un autre a la place : le moniteur ne retrouvait pas ce qu'il
     * avait enseigne. Pire, une seance du jour deja commentee etait comptee
     * comme « a venir », donc ni effacee ni refusee, et la suppression tombait
     * sur une violation de cle etrangere.
     */
    @Query("""
            select s.attaque.id, count(s) from CoursSeance s
             where s.attaque is not null and s.group.club.id = :clubId and s.date > :jour
             group by s.attaque.id
            """)
    List<Object[]> coursParAttaqueDepuis(@Param("clubId") Long clubId,
                                         @Param("jour") LocalDate jour);

    /** [identifiant d'attaque, nombre de cours] ce jour-la ou avant. */
    @Query("""
            select s.attaque.id, count(s) from CoursSeance s
             where s.attaque is not null and s.group.club.id = :clubId and s.date <= :jour
             group by s.attaque.id
            """)
    List<Object[]> coursParAttaqueAvant(@Param("clubId") Long clubId,
                                        @Param("jour") LocalDate jour);

    /** Les cours a venir batis sur cette attaque : ceux qu'un retrait oblige a refaire. */
    @Query("""
            select s from CoursSeance s
             where s.attaque.id = :attaqueId and s.date > :jour
            """)
    List<CoursSeance> aVenirPourAttaque(@Param("attaqueId") Long attaqueId,
                                        @Param("jour") LocalDate jour);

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

    /**
     * Les seances d'un groupe sur une periode, leurs lignes comprises.
     *
     * <h2>Pourquoi cette requete existe</h2>
     * La generation parcourt une saison entiere. Demander la seance de chaque
     * date une par une faisait une requete par date — quatre-vingts pour un
     * groupe, cinq cents pour un club — et vider {@code lignes}, paresseuse, en
     * ajoutait autant. Une seule requete les rend toutes, chargees.
     *
     * <p>Elle rend des doublons, une jointure sur collection produisant une
     * ligne par enfant : l'appelant range par date dans une {@code Map}, ce qui
     * dedoublonne au passage.</p>
     */
    @Query("""
            select s from CoursSeance s
              left join fetch s.lignes l
             where s.group = :group and s.date >= :debut and s.date <= :fin
            """)
    List<CoursSeance> avecLignesEntre(@Param("group") TrainingGroup group,
                                      @Param("debut") LocalDate debut,
                                      @Param("fin") LocalDate fin);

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
