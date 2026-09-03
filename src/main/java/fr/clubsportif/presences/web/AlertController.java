package fr.clubsportif.presences.web;

import fr.clubsportif.presences.domain.Monitor;
import fr.clubsportif.presences.security.CurrentUser;
import fr.clubsportif.presences.service.AlertService;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/** Notifications du moniteur : cloche, liste, et fermeture des pop-up. */
@Controller
@RequestMapping("/alertes")
public class AlertController {

    private final AlertService alertService;
    private final CurrentUser currentUser;

    public AlertController(AlertService alertService, CurrentUser currentUser) {
        this.alertService = alertService;
        this.currentUser = currentUser;
    }

    @GetMapping
    public String list(Model model) {
        Monitor monitor = currentUser.requireMonitor();
        model.addAttribute("alerts", alertService.inbox(monitor));
        return "alertes";
    }

    @PostMapping("/{id}/vue")
    public String dismissPopup(@PathVariable Long id,
                               @RequestParam(value = "retour", defaultValue = "/") String back) {
        alertService.dismissPopup(id, currentUser.requireMonitor());
        return "redirect:" + safe(back);
    }

    @PostMapping("/{id}/lue")
    public String markRead(@PathVariable Long id) {
        alertService.markRead(id, currentUser.requireMonitor());
        return "redirect:/alertes";
    }

    @PostMapping("/{id}/traitee")
    public String resolve(@PathVariable Long id, RedirectAttributes redirect) {
        alertService.resolve(id, currentUser.requireMonitor());
        redirect.addFlashAttribute("info", "Alerte marquee comme traitee.");
        return "redirect:/alertes";
    }

    /** N'accepte qu'une redirection interne. */
    private String safe(String back) {
        return back != null && back.startsWith("/") && !back.startsWith("//") ? back : "/";
    }
}
