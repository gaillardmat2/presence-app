package fr.clubsportif.presences.web;

import fr.clubsportif.presences.domain.AppModule;
import fr.clubsportif.presences.domain.Monitor;
import fr.clubsportif.presences.security.CurrentUser;
import fr.clubsportif.presences.security.MonitorPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

/**
 * Point d'entree.
 *
 * <p>Un moniteur atterrit sur l'appel de son groupe : c'est tout ce qu'il vient
 * faire. Un gerant de club, lui, a deux metiers dans la meme application, et on
 * lui demande une fois lequel il ouvre — puis on s'en souvient, parce que
 * reposer chaque matin une question deja tranchee est le meilleur moyen de la
 * faire lire de travers.</p>
 */
@Controller
public class HomeController {

    private final CurrentUser currentUser;

    public HomeController(CurrentUser currentUser) {
        this.currentUser = currentUser;
    }

    @GetMapping("/")
    public String home(Model model) {
        Monitor monitor = currentUser.requireMonitor();
        MonitorPrincipal me = currentUser.requirePrincipal();

        // Le module est lu sur la fiche et non sur le principal : juste apres
        // une bascule, la session porte encore l'ancien choix.
        //
        // La destination vient du module lui-meme (AppModule.getHome), et non
        // d'un test par module : un troisieme est arrive, un quatrieme
        // arrivera, et une liste ecrite ici finirait par en oublier un.
        if (me.isPlusieursModules()) {
            AppModule module = monitor.getActiveModule();
            if (module == null) {
                return "redirect:/modules";
            }
            if (module != AppModule.PRESENCES) {
                return "redirect:" + module.getHome();
            }
        }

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
