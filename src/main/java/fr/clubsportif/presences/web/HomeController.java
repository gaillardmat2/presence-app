package fr.clubsportif.presences.web;

import fr.clubsportif.presences.domain.Monitor;
import fr.clubsportif.presences.security.CurrentUser;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

/** Point d'entree : chaque moniteur atterrit sur l'appel de son groupe. */
@Controller
public class HomeController {

    private final CurrentUser currentUser;

    public HomeController(CurrentUser currentUser) {
        this.currentUser = currentUser;
    }

    @GetMapping("/")
    public String home(Model model) {
        Monitor monitor = currentUser.requireMonitor();
        if (monitor.getGroup() == null) {
            if (monitor.isAdmin()) {
                return "redirect:/admin";
            }
            model.addAttribute("message",
                    "Vous n'etes rattache a aucun groupe. Un administrateur du club doit vous en assigner un.");
            return "sans-groupe";
        }
        return "redirect:/appel";
    }

    @GetMapping("/hors-ligne")
    public String offline() {
        return "hors-ligne";
    }
}
