package fr.clubsportif.presences.web.admin;

import fr.clubsportif.presences.domain.Club;
import fr.clubsportif.presences.domain.ClubEvent;
import fr.clubsportif.presences.domain.Montants;
import fr.clubsportif.presences.security.CurrentUser;
import fr.clubsportif.presences.service.ClubEventService;
import fr.clubsportif.presences.service.ClubService;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.time.LocalDate;

/**
 * Les stages, cote gestion : creer, fixer le prix, supprimer, reporter la
 * recette au livre. Tenir la feuille se fait sur l'ecran du moniteur.
 */
@Controller
@RequestMapping("/admin/stages")
public class AdminEventController {

    private final ClubEventService stages;
    private final ClubService clubService;
    private final AdminSupport support;
    private final CurrentUser currentUser;

    public AdminEventController(ClubEventService stages,
                                ClubService clubService,
                                AdminSupport support,
                                CurrentUser currentUser) {
        this.stages = stages;
        this.clubService = clubService;
        this.support = support;
        this.currentUser = currentUser;
    }

    @GetMapping
    public String liste(@RequestParam(value = "club", required = false) Long clubId, Model model) {
        Club club = support.prepare(model, clubId);
        model.addAttribute("stages", stages.duClub(club.getId()));
        model.addAttribute("aujourdHui", LocalDate.now());
        return "admin/stages";
    }

    @PostMapping
    public String enregistrer(@RequestParam(value = "id", required = false) Long id,
                              @RequestParam("club") Long clubId,
                              @RequestParam("titre") String titre,
                              @RequestParam("date")
                              @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
                              @RequestParam(value = "lieu", required = false) String lieu,
                              @RequestParam(value = "prix", required = false) String prix,
                              @RequestParam(value = "notes", required = false) String notes,
                              RedirectAttributes redirect) {
        try {
            long centimes = prix == null || prix.isBlank() ? 0 : Montants.centimes(prix);
            ClubEvent stage = stages.enregistrer(id, clubId, titre, date, lieu, centimes, notes,
                    currentUser.requireMonitor());
            redirect.addFlashAttribute("info", id == null
                    ? "Stage « " + stage.getTitle() + " » créé. Les moniteurs du club peuvent maintenant "
                            + "en tenir la feuille."
                    : "Stage mis à jour.");
        } catch (IllegalArgumentException e) {
            redirect.addFlashAttribute("error", "Montant invalide.");
        } catch (ResponseStatusException e) {
            redirect.addFlashAttribute("error", e.getReason());
        }
        return "redirect:/admin/stages?club=" + clubId;
    }

    @PostMapping("/{id}/supprimer")
    public String supprimer(@PathVariable Long id,
                            @RequestParam("club") Long clubId,
                            RedirectAttributes redirect) {
        try {
            redirect.addFlashAttribute("info", "Stage « " + stages.supprimer(id) + " » supprimé.");
        } catch (ResponseStatusException e) {
            redirect.addFlashAttribute("error", e.getReason());
        }
        return "redirect:/admin/stages?club=" + clubId;
    }

    @PostMapping("/{id}/reporter")
    public String reporter(@PathVariable Long id,
                           @RequestParam("club") Long clubId,
                           RedirectAttributes redirect) {
        try {
            var recette = stages.reporterAuLivre(id, currentUser.requireMonitor());
            redirect.addFlashAttribute("info", "Recette de " + recette.getAmountLabel()
                    + " EUR inscrite au livre, en « Autres recettes ».");
        } catch (ResponseStatusException e) {
            redirect.addFlashAttribute("error", e.getReason());
        }
        return "redirect:/admin/stages?club=" + clubId;
    }
}
