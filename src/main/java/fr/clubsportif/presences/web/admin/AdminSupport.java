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

    public Club resolveClub(Long requestedClubId) {
        var principal = currentUser.requirePrincipal();
        Long clubId = requestedClubId;
        if (clubId == null) {
            clubId = principal.getClubId();
        }
        if (clubId == null) {
            List<Club> clubs = clubRepository.findAllByOrderByNameAsc();
            if (clubs.isEmpty()) {
                // Base neuve, ou base remise a zero : ce n'est pas une erreur,
                // c'est un premier club a creer.
                throw new NoClubYetException(
                        "Aucun club n'existe encore. Creez le premier : tout le reste s'y rattache.");
            }
            return clubs.get(0);
        }
        guard.requireClubAccess(clubId);
        Long finalClubId = clubId;
        return clubRepository.findById(clubId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Club " + finalClubId + " introuvable"));
    }

    /** Ajoute le club courant et, pour un sysadmin, la liste des clubs. */
    public Club prepare(Model model, Long requestedClubId) {
        Club club = resolveClub(requestedClubId);
        model.addAttribute("club", club);
        if (currentUser.requirePrincipal().isSysadmin()) {
            model.addAttribute("allClubs", clubRepository.findAllByOrderByNameAsc());
        }
        return club;
    }

    /** Suffixe de redirection conservant le club selectionne par un sysadmin. */
    public String clubParam(Club club) {
        return currentUser.requirePrincipal().isSysadmin() ? "?club=" + club.getId() : "";
    }
}
