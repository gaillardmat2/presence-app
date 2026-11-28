package fr.clubsportif.presences.web;

import fr.clubsportif.presences.domain.Club;
import org.springframework.http.HttpStatus;
import org.springframework.ui.Model;
import org.springframework.web.server.ResponseStatusException;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

/**
 * Le choix du club affiche, pour les ecrans qui en proposent un : la
 * comptabilite, la banque, les cours, les sondages.
 *
 * <p>Ces quatre ecrans faisaient la meme chose, chacun avec sa copie du code :
 * garder les clubs auxquels on a droit, prendre celui demande dans l'adresse,
 * sinon le club actif, sinon le premier. Il n'y a plus qu'une copie, ici. Seule
 * la regle « a quels clubs a-t-on droit ? » change d'un ecran a l'autre : elle
 * est passee en parametre.</p>
 */
public final class ChoixDuClub {

    private ChoixDuClub() {
    }

    /**
     * Les clubs que la regle autorise, dans l'ordre de la liste recue.
     *
     * @param tous     tous les clubs
     * @param autorise la regle de l'ecran, qui recoit l'identifiant du club
     */
    public static List<Club> visibles(List<Club> tous, Predicate<Long> autorise) {
        List<Club> visibles = new ArrayList<>();
        for (Club club : tous) {
            if (autorise.test(club.getId())) {
                visibles.add(club);
            }
        }
        return visibles;
    }

    /**
     * Le club a afficher.
     *
     * <ul>
     *   <li>un club demande dans l'adresse : celui-la, s'il est dans la liste ;
     *       sinon un refus — la personne doit savoir qu'elle ne regarde pas ce
     *       qu'elle a demande, plutot que voir un autre club en silence ;</li>
     *   <li>rien de demande : le club actif de la personne, s'il est dans la liste ;</li>
     *   <li>a defaut : le premier de la liste.</li>
     * </ul>
     *
     * @param clubs   les clubs visibles (voir {@link #visibles})
     * @param demande l'identifiant demande dans l'adresse, ou null
     * @param actif   le club actif de la personne, ou null
     */
    public static Club choisir(List<Club> clubs, Long demande, Long actif) {
        if (clubs.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "Aucun club ne vous est ouvert sur cet écran");
        }
        if (demande != null) {
            for (Club club : clubs) {
                if (demande.equals(club.getId())) {
                    return club;
                }
            }
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Ce club ne vous est pas accessible");
        }
        for (Club club : clubs) {
            if (club.getId().equals(actif)) {
                return club;
            }
        }
        return clubs.get(0);
    }

    /** Ce que toutes ces pages affichent du club : lui, la liste, et s'il y a un choix a faire. */
    public static void dansLaPage(Model model, Club club, List<Club> clubs) {
        model.addAttribute("club", club);
        model.addAttribute("clubs", clubs);
        model.addAttribute("plusieursClubs", clubs.size() > 1);
    }
}
