package fr.clubsportif.presences.repository;

import fr.clubsportif.presences.domain.BankTransaction;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface BankTransactionRepository extends JpaRepository<BankTransaction, Long> {

    /**
     * L'empreinte deja vue ? C'est cette question, posee ligne par ligne a
     * l'import, qui empeche un extrait importe deux fois de creer deux fois les
     * memes mouvements.
     */
    Optional<BankTransaction> findByClubIdAndExternalRef(Long clubId, String externalRef);

    List<BankTransaction> findByStatementIdOrderByValueDateAscIdAsc(Long statementId);

    /** Les lignes d'un exercice, dans l'ordre ou on les lit. */
    @Query("select t from BankTransaction t"
            + " where t.club.id = :clubId"
            + " and t.valueDate >= :debut and t.valueDate <= :fin"
            + " order by t.valueDate asc, t.id asc")
    List<BankTransaction> ofPeriod(@Param("clubId") Long clubId,
                                   @Param("debut") LocalDate debut,
                                   @Param("fin") LocalDate fin);

    /** Combien de lignes de cet extrait sont deja rapprochees : on ne le supprime pas alors. */
    long countByStatementIdAndMatchedEntryIsNotNull(Long statementId);

    long countByClubIdAndMatchedEntryIsNull(Long clubId);
}
