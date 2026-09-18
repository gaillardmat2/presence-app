package fr.clubsportif.presences.repository;

import fr.clubsportif.presences.domain.Club;
import fr.clubsportif.presences.domain.CoursAttaque;
import fr.clubsportif.presences.domain.CoursCleFinale;
import fr.clubsportif.presences.domain.CoursTechnique;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface CoursTechniqueRepository extends JpaRepository<CoursTechnique, Long> {

    /**
     * Tout le catalogue d'un club, en une requete.
     *
     * <h2>Deux collections, et une seule jointure</h2>
     * Une defense porte desormais deux ensembles : ses attaques et ses cles
     * finales. Les joindre toutes les deux dans la meme requete produit le
     * produit cartesien des deux — trois attaques et deux cles donnent six
     * lignes pour une defense — et Hibernate refuse carrement deux
     * {@code join fetch} sur des collections de type {@code List}. Les deux
     * sont des {@code Set} et restent en chargement immediat : la requete n'en
     * joint aucune, et Hibernate les ramene en deux requetes supplementaires
     * pour tout le lot. Deux requetes de plus valent mieux qu'un produit
     * cartesien, et infiniment mieux que le N+1 d'avant.
     */
    @Query("""
            select t from CoursTechnique t
             where t.club = :club
             order by t.nom asc
            """)
    List<CoursTechnique> duClub(@Param("club") Club club);

    /** Les defenses qui repondent a cette attaque. */
    @Query("select t from CoursTechnique t join t.attaques a where a = :attaque")
    List<CoursTechnique> repondantA(@Param("attaque") CoursAttaque attaque);

    /** Les defenses qui admettent cette cle finale. */
    @Query("select t from CoursTechnique t join t.clesFinales c where c = :cle")
    List<CoursTechnique> admettant(@Param("cle") CoursCleFinale cle);

    long countByClub(Club club);
}
