package fr.clubsportif.presences.web.admin;

import fr.clubsportif.presences.domain.Club;
import fr.clubsportif.presences.security.CurrentUser;
import fr.clubsportif.presences.service.WeekdayPassService;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/**
 * Les laissez-passer d'un club : accorder ou refuser d'encadrer une seance d'un
 * jour reserve aux ceintures noires.
 *
 * <p>Un ecran a part, et non un coin de la fiche du moniteur : une demande
 * arrive quand elle arrive, et doit se voir sans qu'on aille la chercher fiche
 * par fiche. C'est aussi ce qui permet de repondre a trois demandes de suite un
 * dimanche soir.</p>
 */
@Controller
@RequestMapping("/admin/laissez-passer")
public class AdminPassController {

    private final WeekdayPassService passService;
    private final AdminSupport support;
    private final CurrentUser currentUser;

    public AdminPassController(WeekdayPassService passService,
                               AdminSupport support,
                               CurrentUser currentUser) {
        this.passService = passService;
        this.support = support;
        this.currentUser = currentUser;
    }

    @GetMapping
    public String page(@RequestParam(value = "club", required = false) Long clubId, Model model) {
        Club club = support.prepare(model, clubId);
        model.addAttribute("demandes", passService.pending(club.getId()));
        return "admin/laissez-passer";
    }

    @PostMapping("/{id}")
    public String decider(@PathVariable Long id,
                          @RequestParam("decision") String decision,
                          @RequestParam(value = "note", required = false) String note,
                          @RequestParam(value = "club", required = false) Long clubId,
                          RedirectAttributes redirect) {

        boolean accorde = "accorder".equalsIgnoreCase(decision);
        var demande = passService.decide(id, accorde, note, currentUser.requireMonitor());
        redirect.addFlashAttribute("info", accorde
                ? "Laissez-passer accorde a " + demande.getMonitor().getFullName()
                        + " pour la seance du " + demande.getSessionDate() + "."
                : "Demande refusee. " + demande.getMonitor().getFullName() + " en est averti.");
        return "redirect:/admin/laissez-passer" + (clubId == null ? "" : "?club=" + clubId);
    }
}
