package fr.clubsportif.presences.repository;

import fr.clubsportif.presences.domain.CashEntry;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;

public interface CashEntryRepository extends JpaRepository<CashEntry, Long> {

    /**
     * Le livre d'un exercice, dans l'ordre ou on le lit : par date, puis par
     * ordre de saisie. Deux mouvements du meme jour gardent ainsi la suite dans
     * laquelle ils ont ete inscrits.
     */
    @Query("""
            select e from CashEntry e
             where e.club.id = :clubId
               and e.entryDate >= :debut and e.entryDate <= :fin
             order by e.entryDate asc, e.id asc
            """)
    List<CashEntry> ofPeriod(@Param("clubId") Long clubId,
                             @Param("debut") LocalDate debut,
                             @Param("fin") LocalDate fin);

    /**
     * La date du dernier mouvement inscrit, ou null si le livre est vide.
     *
     * <p>Sert a ouvrir la comptabilite sur un exercice qui porte quelque chose.
     * Un tableau de bord a zero parce qu'on est en janvier d'une annee neuve,
     * alors que l'exercice precedent est plein, ne se lit pas comme « rien
     * cette annee » : il se lit comme « l'application a perdu mes chiffres ».</p>
     */
    @Query("select max(e.entryDate) from CashEntry e where e.club.id = :clubId")
    LocalDate derniereDate(@Param("clubId") Long clubId);

    /**
     * Le livre d'un club est-il vide ? Lu avant la suppression du club : sans
     * cette question, la cle etrangere repondrait a notre place, en SQL brut et
     * sur un ecran d'erreur.
     */
    long countByClubId(Long clubId);
}
