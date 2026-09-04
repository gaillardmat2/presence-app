package fr.clubsportif.presences.web;

import fr.clubsportif.presences.domain.Club;
import fr.clubsportif.presences.domain.Monitor;
import fr.clubsportif.presences.domain.TrainingGroup;
import fr.clubsportif.presences.repository.TrainingGroupRepository;
import fr.clubsportif.presences.security.AccessGuard;
import fr.clubsportif.presences.security.CurrentUser;
import fr.clubsportif.presences.service.StatisticsService;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

/**
 * Ecran de statistiques.
 *
 * Un moniteur y lit celles de son groupe. Un administrateur, ou un moniteur
 * expressement designe, peut choisir n'importe quel groupe de son club et
 * consulter la vue comparative.
 */
@Controller
@RequestMapping("/statistiques")
public class StatisticsController {

    private final StatisticsService statistics;
    private final TrainingGroupRepository groupRepository;
    private final CurrentUser currentUser;
    private final AccessGuard guard;

    public StatisticsController(StatisticsService statistics,
                                TrainingGroupRepository groupRepository,
                                CurrentUser currentUser,
                                AccessGuard guard) {
        this.statistics = statistics;
        this.groupRepository = groupRepository;
        this.currentUser = currentUser;
        this.guard = guard;
    }

    @GetMapping
    public String group(@RequestParam(value = "groupe", required = false) Long groupId,
                        @RequestParam(value = "semaines", defaultValue = "12") int weeks,
                        Model model) {

        Monitor monitor = currentUser.requireMonitor();
        TrainingGroup group = resolve(monitor, groupId);
        if (group == null) {
            throw new NoGroupAssignedException(
                    "Vous n'etes rattache a aucun groupe : il n'y a pas de statistiques a afficher.");
        }

        guard.requireStatisticsAccess(group.getId());

        model.addAttribute("stats", statistics.forGroup(group, weeks));
        model.addAttribute("weeks", statistics.boundWeeks(weeks));
        model.addAttribute("group", group);
        model.addAttribute("selectableGroups", selectableGroups(monitor));
        model.addAttribute("canSeeAll", guard.canSeeAllStatistics());
        return "statistiques";
    }

    /** Vue comparative, reservee a qui dispose de l'acces a tous les groupes. */
    @GetMapping("/tous")
    public String allGroups(@RequestParam(value = "semaines", defaultValue = "12") int weeks, Model model) {
        if (!guard.canSeeAllStatistics()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "Les statistiques de tous les groupes ne vous sont pas accessibles");
        }
        Monitor monitor = currentUser.requireMonitor();
        Club club = monitor.getClub();
        if (club == null) {
            throw new NoGroupAssignedException(
                    "Aucun club n'est rattache a votre compte : les statistiques ne sont pas disponibles.");
        }

        model.addAttribute("stats", statistics.forClub(club, weeks));
        model.addAttribute("weeks", statistics.boundWeeks(weeks));
        model.addAttribute("club", club);
        model.addAttribute("canSeeAll", true);
        return "statistiques-club";
    }

    /** Groupe demande s'il est precise, sinon celui du moniteur. */
    private TrainingGroup resolve(Monitor monitor, Long groupId) {
        if (groupId == null) {
            return monitor.getGroup();
        }
        return groupRepository.findById(groupId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Groupe introuvable"));
    }

    /** Groupes proposes dans le selecteur : vide pour un moniteur ordinaire. */
    private List<TrainingGroup> selectableGroups(Monitor monitor) {
        if (!guard.canSeeAllStatistics() || monitor.getClub() == null) {
            return List.of();
        }
        return groupRepository.findByClubAndActiveTrueOrderByNameAsc(monitor.getClub());
    }
}
