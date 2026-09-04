package fr.clubsportif.presences.web;

import fr.clubsportif.presences.domain.Monitor;
import fr.clubsportif.presences.security.CurrentUser;
import fr.clubsportif.presences.service.AccountJournal;
import fr.clubsportif.presences.service.AlertService;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.time.Instant;

/**
 * Notifications du moniteur : cloche, liste, et fermeture des pop-up.
 *
 * L'ecran reunit deux natures d'information qui ne se traitent pas de la meme
 * facon, d'ou deux sections plutot qu'un flux unique :
 *   - le journal du compte, qui se lit ;
 *   - les alertes du groupe, qui se traitent.
 */
@Controller
@RequestMapping("/alertes")
public class AlertController {

    private final AlertService alertService;
    private final AccountJournal journal;
    private final CurrentUser currentUser;

    public AlertController(AlertService alertService,
                           AccountJournal journal,
                           CurrentUser currentUser) {
        this.alertService = alertService;
        this.journal = journal;
        this.currentUser = currentUser;
    }

    @GetMapping
    public String list(Model model) {
        Monitor monitor = currentUser.requireMonitor();

        // Retenue AVANT d'etre remise a jour : c'est elle qui permet a la vue de
        // marquer les lignes neuves.
        Instant seenBefore = monitor.getNotificationsSeenAt();

        model.addAttribute("alerts", alertService.inbox(monitor));
        model.addAttribute("accountEvents", journal.recent(monitor));
        model.addAttribute("seenBefore", seenBefore);

        journal.markSeen(monitor);

        // GlobalModelAdvice a calcule la pastille avant ce marquage : sans cette
        // ligne, la cloche continuerait d'annoncer des nouveautes sur l'ecran
        // qui vient de les afficher.
        model.addAttribute("unreadAlerts", alertService.unreadCount(monitor));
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
