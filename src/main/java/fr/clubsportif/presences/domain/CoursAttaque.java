package fr.clubsportif.presences.domain;

import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

/**
 * Une attaque du repertoire du club.
 *
 * <h2>Pourquoi elles ont leur propre table</h2>
 * Parce qu'elles sont peu nombreuses et qu'elles reviennent sans cesse. Les
 * ressaisir sur chaque defense aurait produit, en quelques semaines, trois
 * orthographes de la meme attaque — et un cours qui croit travailler deux
 * attaques quand il n'en travaille qu'une. Une liste fermee, choisie dans un
 * menu, rend cette derive impossible et permet de renommer une attaque en un
 * seul endroit.
 *
 * <h2>Desactiver plutot que supprimer</h2>
 * Une attaque qui sort du programme reste attachee aux cours deja donnes : la
 * supprimer effacerait ce qui a reellement ete travaille. {@code actif} la
 * retire des listes de saisie et de la generation, sans toucher au passe.
 */
@Entity
@Table(name = "cours_attaque",
        uniqueConstraints = @UniqueConstraint(name = "uk_cours_attaque_nom",
                columnNames = {"club_id", "nom"}))
public class CoursAttaque extends ElementDeCours {

    // Tous les champs et leurs accesseurs sont dans ElementDeCours : cette classe
    // ne fait que nommer sa table.
}
