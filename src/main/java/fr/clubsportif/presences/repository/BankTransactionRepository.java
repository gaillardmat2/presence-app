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

    /**
     * Les lignes bancaires rattachees a ce mouvement du livre.
     *
     * <p>Une seule, en pratique. La question se pose avant d'effacer un
     * mouvement : la cle etrangere le mettrait a null d'elle-meme, mais un lien
     * qu'on defait explicitement est un lien qu'on peut compter.</p>
     */
    List<BankTransaction> findByMatchedEntryId(Long entryId);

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

    /**
     * La date du dernier mouvement connu, tous exercices confondus.
     *
     * <p>Sert a ouvrir l'ecran sur un exercice qui a quelque chose a montrer.
     * Une seule agregation, sans fonction de date : « extraire l'annee » en
     * JPQL se traduit differemment selon la base, et cette requete-la doit
     * marcher sur H2 comme sur PostgreSQL.</p>
     */
    @Query("select max(t.valueDate) from BankTransaction t where t.club.id = :clubId")
    LocalDate derniereDate(@Param("clubId") Long clubId);
}
