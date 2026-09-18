package fr.clubsportif.presences.repository;

import fr.clubsportif.presences.domain.CoursLigne;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;

/**
 * Ce qui relie le catalogue aux cours deja ecrits.
 *
 * <h2>Pourquoi des comptages groupes</h2>
 * L'ecran du catalogue affiche, sur chaque ligne, combien de cours a venir s'en
 * servent : c'est ce chiffre qui permet d'annoncer l'effet d'une suppression
 * avant de la faire. Le demander ligne par ligne ferait cent requetes sur un
 * catalogue de cent defenses. Une requete groupee les rend toutes d'un coup.
 *
 * <h2>Ou passe la frontiere du jour</h2>
 * « A venir » veut dire <strong>apres</strong> aujourd'hui, et « donnes »
 * aujourd'hui compris. Le cours du soir meme a peut-etre deja eu lieu : le
 * compter parmi les cours a venir le rendait effacable, et la regeneration en
 * composait un autre pendant que le moniteur redigeait son retour sur le
 * premier. Voir {@code CoursSeanceRepository.coursParAttaqueDepuis} pour le
 * detail du raisonnement.
 */
public interface CoursLigneRepository extends JpaRepository<CoursLigne, Long> {

    /** [identifiant de technique, nombre de cours] apres ce jour. */
    @Query("""
            select l.technique.id, count(distinct l.seance.id) from CoursLigne l
             where l.technique.club.id = :clubId and l.seance.date > :jour
             group by l.technique.id
            """)
    List<Object[]> coursParTechniqueDepuis(@Param("clubId") Long clubId,
                                           @Param("jour") LocalDate jour);

    /** [identifiant de technique, nombre de cours] ce jour-la ou avant. */
    @Query("""
            select l.technique.id, count(distinct l.seance.id) from CoursLigne l
             where l.technique.club.id = :clubId and l.seance.date <= :jour
             group by l.technique.id
            """)
    List<Object[]> coursParTechniqueAvant(@Param("clubId") Long clubId,
                                          @Param("jour") LocalDate jour);

    @Query("""
            select l.cleFinale.id, count(distinct l.seance.id) from CoursLigne l
             where l.cleFinale is not null and l.technique.club.id = :clubId
               and l.seance.date > :jour
             group by l.cleFinale.id
            """)
    List<Object[]> coursParCleDepuis(@Param("clubId") Long clubId,
                                     @Param("jour") LocalDate jour);

    @Query("""
            select l.cleFinale.id, count(distinct l.seance.id) from CoursLigne l
             where l.cleFinale is not null and l.technique.club.id = :clubId
               and l.seance.date <= :jour
             group by l.cleFinale.id
            """)
    List<Object[]> coursParCleAvant(@Param("clubId") Long clubId,
                                    @Param("jour") LocalDate jour);

    /** Les lignes d'un cours a venir qui citent cette technique. */
    @Query("""
            select l from CoursLigne l
             where l.technique.id = :techniqueId and l.seance.date > :jour
            """)
    List<CoursLigne> aVenirPourTechnique(@Param("techniqueId") Long techniqueId,
                                         @Param("jour") LocalDate jour);

    /** Les lignes d'un cours a venir qui citent cette cle finale. */
    @Query("""
            select l from CoursLigne l
             where l.cleFinale.id = :cleId and l.seance.date > :jour
            """)
    List<CoursLigne> aVenirPourCle(@Param("cleId") Long cleId,
                                   @Param("jour") LocalDate jour);
}
