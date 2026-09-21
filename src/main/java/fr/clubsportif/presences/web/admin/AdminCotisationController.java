package fr.clubsportif.presences.web.admin;

import fr.clubsportif.presences.domain.Club;
import fr.clubsportif.presences.domain.Season;
import fr.clubsportif.presences.domain.Student;
import fr.clubsportif.presences.security.AccessGuard;
import fr.clubsportif.presences.security.CurrentUser;
import fr.clubsportif.presences.service.ClubService;
import fr.clubsportif.presences.service.CotisationService;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/**
 * L'onglet Cotisations de l'administration : qui a paye, qui non.
 *
 * <p>Sous {@code /admin/**}, donc reserve aux gerants de club et a
 * l'administrateur systeme par {@code SecurityConfig} ; chaque geste verifie en
 * plus le club de l'eleve concerne.</p>
 */
@Controller
@RequestMapping("/admin/cotisations")
public class AdminCotisationController {

    private final CotisationService cotisations;
    private final ClubService clubService;
    private final AdminSupport support;
    private final CurrentUser currentUser;
    private final AccessGuard guard;

    public AdminCotisationController(CotisationService cotisations,
                                     ClubService clubService,
                                     AdminSupport support,
                                     CurrentUser currentUser,
                                     AccessGuard guard) {
        this.cotisations = cotisations;
        this.clubService = clubService;
        this.support = support;
        this.currentUser = currentUser;
        this.guard = guard;
    }

    @GetMapping
    public String liste(@RequestParam(value = "club", required = false) Long clubId,
                        @RequestParam(value = "saison", required = false) Integer saison,
                        @RequestParam(value = "groupe", required = false) Long groupId,
                        @RequestParam(value = "filtre", required = false) String filtre,
                        Model model) {
        Club club = support.prepare(model, clubId);
        if (groupId != null) {
            guard.requireGroupAccess(groupId);
        }
        int choisie = cotisations.saison(saison);
        CotisationService.Filtre f = CotisationService.Filtre.parse(filtre);

        model.addAttribute("saison", choisie);
        model.addAttribute("saisonLibelle", Season.label(choisie));
        model.addAttribute("saisons", cotisations.saisons());
        model.addAttribute("saisonCourante", Season.courante());
        model.addAttribute("groups", clubService.groupsOf(club));
        model.addAttribute("selectedGroupId", groupId);
        model.addAttribute("filtre", f.getCle());
        model.addAttribute("etat", cotisations.etat(club.getId(), choisie, groupId, f));
        return "admin/cotisations";
    }

    /**
     * Coche ou decoche un eleve.
     *
     * <p>{@code retour} ne prend que deux valeurs connues : une adresse de retour
     * libre ferait de ce formulaire une redirection ouverte.</p>
     */
    @PostMapping("/{id}")
    public String marquer(@PathVariable Long id,
                          @RequestParam("saison") Integer saison,
                          @RequestParam("paye") boolean paye,
                          @RequestParam(value = "retour", required = false) String retour,
                          @RequestParam(value = "groupe", required = false) Long groupId,
                          @RequestParam(value = "filtre", required = false) String filtre,
                          RedirectAttributes redirect) {
        Student eleve;
        try {
            eleve = cotisations.marquer(id, saison, paye, currentUser.requireMonitor());
            redirect.addFlashAttribute("info", eleve.getFullName() + (paye
                    ? " : cotisation " + Season.label(saison) + " payée."
                    : " : cotisation " + Season.label(saison) + " remise à non payée."));
        } catch (ResponseStatusException e) {
            if (e.getStatusCode().value() != 400) {
                throw e;
            }
            redirect.addFlashAttribute("error", e.getReason());
            return "redirect:/admin/cotisations";
        }

        if ("fiche".equals(retour)) {
            return "redirect:/admin/eleves/" + eleve.getId();
        }
        StringBuilder adresse = new StringBuilder("redirect:/admin/cotisations?club=")
                .append(eleve.getGroup().getClub().getId())
                .append("&saison=").append(saison)
                .append("&filtre=").append(CotisationService.Filtre.parse(filtre).getCle());
        if (groupId != null) {
            adresse.append("&groupe=").append(groupId);
        }
        return adresse.toString();
    }
}
