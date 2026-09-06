package fr.clubsportif.presences.web.admin;

import fr.clubsportif.presences.domain.Club;
import fr.clubsportif.presences.repository.ClubRepository;
import fr.clubsportif.presences.security.AccessGuard;
import fr.clubsportif.presences.security.CurrentUser;
import fr.clubsportif.presences.web.NoClubYetException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.ui.Model;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

/**
 * Choix du club courant dans l'administration : un administrateur de club est
 * fixe sur le sien, un sysadmin peut basculer avec le parametre "club".
 */
@Component
public class AdminSupport {

    private final ClubRepository clubRepository;
    private final CurrentUser currentUser;
    private final AccessGuard guard;

    public AdminSupport(ClubRepository clubRepository, CurrentUser currentUser, AccessGuard guard) {
        this.clubRepository = clubRepository;
        this.currentUser = currentUser;
        this.guard = guard;
    }

    /**
     * Le club sur lequel travaille l'ecran d'administration.
     *
     * <p>Sans parametre, on ouvre sur le club en cours — <strong>a condition
     * qu'il soit administrable</strong>. Quelqu'un qui est simple moniteur dans
     * un club et gerant dans un autre voyait sinon l'administration lui claquer
     * la porte au nez, alors qu'il y avait droit a un club pres.</p>
     */
    public Club resolveClub(Long requestedClubId) {
        var principal = currentUser.requirePrincipal();

        if (requestedClubId != null) {
            guard.requireClubAccess(requestedClubId);
            return charger(requestedClubId);
        }

        Long courant = principal.getClubId();
        if (courant != null && guard.canAccessClub(courant)) {
            return charger(courant);
        }

        // Repli : le premier club administrable. Pour un sysadmin sans
        // rattachement, c'est le premier club tout court.
        var administres = principal.administeredClubs();
        if (!administres.isEmpty() && !principal.isSysadmin()) {
            return charger(administres.get(0).id());
        }

        List<Club> clubs = clubRepository.findAllByOrderByNameAsc();
        if (clubs.isEmpty()) {
            // Base neuve, ou base remise a zero : ce n'est pas une erreur,
            // c'est un premier club a creer.
            throw new NoClubYetException(
                    "Aucun club n'existe encore. Creez le premier : tout le reste s'y rattache.");
        }
        if (!administres.isEmpty()) {
            return charger(administres.get(0).id());
        }
        return clubs.get(0);
    }

    private Club charger(Long clubId) {
        return clubRepository.findById(clubId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "Club " + clubId + " introuvable"));
    }

    /**
     * Ajoute le club courant et, des que la personne en administre plusieurs, la
     * liste dans laquelle basculer. Elle n'etait proposee qu'au sysadmin ; un
     * gerant de deux clubs devait donc deviner qu'il fallait changer de club
     * ailleurs, dans la barre du haut, avant que l'ecran lui obeisse.
     */
    public Club prepare(Model model, Long requestedClubId) {
        Club club = resolveClub(requestedClubId);
        model.addAttribute("club", club);

        var principal = currentUser.requirePrincipal();
        if (principal.isSysadmin()) {
            model.addAttribute("allClubs", clubRepository.findAllByOrderByNameAsc());
        } else {
            List<Club> administres = new java.util.ArrayList<>();
            for (var acces : principal.administeredClubs()) {
                clubRepository.findById(acces.id()).ifPresent(administres::add);
            }
            if (administres.size() > 1) {
                model.addAttribute("allClubs", administres);
            }
        }
        return club;
    }

    /** Suffixe de redirection conservant le club choisi a l'ecran. */
    public String clubParam(Club club) {
        var principal = currentUser.requirePrincipal();
        boolean plusieurs = principal.isSysadmin() || principal.administeredClubs().size() > 1;
        return plusieurs ? "?club=" + club.getId() : "";
    }
}
