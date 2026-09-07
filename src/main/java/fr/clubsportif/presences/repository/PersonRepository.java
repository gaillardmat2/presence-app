package fr.clubsportif.presences.repository;

import fr.clubsportif.presences.domain.Person;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface PersonRepository extends JpaRepository<Person, Long> {

    /**
     * Homonymes, pour signaler un doublon au moment de creer une fiche. La
     * comparaison est faite en minuscules et sans espaces de bord : « Dupont »
     * et « dupont  » designent la meme personne, et l'un des deux finit toujours
     * par etre saisi.
     */
    @Query("""
            select p from Person p
             where lower(trim(p.lastName)) = lower(trim(:nom))
               and lower(trim(p.firstName)) = lower(trim(:prenom))
            """)
    List<Person> findHomonymes(@Param("nom") String nom, @Param("prenom") String prenom);
}
