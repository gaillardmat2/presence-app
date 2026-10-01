package fr.clubsportif.presences.web.admin;

import fr.clubsportif.presences.domain.Club;
import fr.clubsportif.presences.security.AccessGuard;
import fr.clubsportif.presences.service.ClubService;
import fr.clubsportif.presences.service.MembreService;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

/**
 * L'onglet Membres : eleves et moniteurs du club, une fois chacun.
 *
 * <p>Sous {@code /admin/**}, donc reserve aux gerants et a l'administrateur
 * systeme. Le club, et le groupe s'il filtre, sont verifies ici en plus.</p>
 */
@Controller
@RequestMapping("/admin/membres")
public class AdminMembreController {

    private final MembreService membres;
    private final ClubService clubService;
    private final AdminSupport support;
    private final AccessGuard guard;

    public AdminMembreController(MembreService membres,
                                 ClubService clubService,
                                 AdminSupport support,
                                 AccessGuard guard) {
        this.membres = membres;
        this.clubService = clubService;
        this.support = support;
        this.guard = guard;
    }

    @GetMapping
    public String liste(@RequestParam(value = "club", required = false) Long clubId,
                        @RequestParam(value = "groupe", required = false) Long groupId,
                        Model model) {
        Club club = support.prepare(model, clubId);
        if (groupId != null) {
            guard.requireGroupAccess(groupId);
            var groupe = clubService.requireGroup(groupId);
            if (!groupe.getClub().getId().equals(club.getId())) {
                throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                        "Ce groupe n'appartient pas a ce club");
            }
        }
        model.addAttribute("groups", clubService.groupsOf(club));
        model.addAttribute("selectedGroupId", groupId);
        model.addAttribute("membres", membres.duClub(club.getId(), groupId));
        return "admin/membres";
    }
}
