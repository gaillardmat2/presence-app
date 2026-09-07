package fr.clubsportif.presences.repository;

import fr.clubsportif.presences.domain.BankStatement;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;

public interface BankStatementRepository extends JpaRepository<BankStatement, Long> {

    List<BankStatement> findByClubIdOrderByImportedAtDesc(Long clubId);

    /**
     * Les extraits qui portent au moins une ligne dans l'exercice.
     *
     * <p>Le critere est la <strong>date des mouvements</strong>, jamais la date
     * d'import : on importe en janvier l'extrait de decembre, et un extrait
     * range sur sa date de depot apparaitrait dans le mauvais exercice — ce qui
     * arrivait, et se voyait.</p>
     *
     * <p>Un extrait a cheval sur deux annees figure donc dans les deux, et
     * c'est correct : il porte des lignes des deux.</p>
     */
    @Query("select distinct s from BankStatement s"
            + " join BankTransaction t on t.statement = s"
            + " where s.club.id = :clubId"
            + " and t.valueDate >= :debut and t.valueDate <= :fin"
            + " order by s.importedAt desc")
    List<BankStatement> ofPeriod(@Param("clubId") Long clubId,
                                 @Param("debut") LocalDate debut,
                                 @Param("fin") LocalDate fin);

    /** Les extraits sans aucune ligne : tout etait deja present a l'import. */
    @Query("select s from BankStatement s"
            + " where s.club.id = :clubId and s.lineCount = 0"
            + " order by s.importedAt desc")
    List<BankStatement> sansLigne(@Param("clubId") Long clubId);
}
