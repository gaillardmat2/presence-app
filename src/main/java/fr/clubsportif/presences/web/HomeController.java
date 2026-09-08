package fr.clubsportif.presences.web;

import fr.clubsportif.presences.domain.Monitor;
import fr.clubsportif.presences.security.CurrentUser;
import fr.clubsportif.presences.security.MonitorPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

/**
 * Point d'entree.
 *
 * <h2>Deux portes, et pas une</h2>
 * La racine est l'<strong>accueil</strong> : elle presente les applications
 * ouvertes a la personne et la laisse choisir. Les presences, elles, ont leur
 * propre adresse, {@code /presences}. C'est ce qui empeche le choix de mener au
 * choix : si les presences habitaient encore la racine, le bouton
 * « Presences » de l'accueil aurait renvoye a l'accueil.
 *
 * <h2>On ne fait choisir que ceux qui ont le choix</h2>
 * Un moniteur n'a qu'une application : lui montrer une porte unique serait un
 * clic pour rien, tous les jours. Il va donc directement a l'appel de son
 * groupe, comme avant. L'ecran d'accueil ne s'ouvre que pour qui gere un club —
 * c'est-a-dire pour qui a plusieurs applications a distinguer.
 *
 * <h2>Le dernier module ouvert est rappele, pas impose</h2>
 * L'accueil marque celui qu'on avait ouvert la derniere fois. Le rouvrir
 * d'autorite priverait du choix qu'on vient d'installer ; ne rien rappeler du
 * tout obligerait a relire les trois cartes chaque matin.
 */
@Controller
public class HomeController {

    private final CurrentUser currentUser;

    public HomeController(CurrentUser currentUser) {
        this.currentUser = currentUser;
    }

    /** L'accueil : le choix des applications, pour qui en a plusieurs. */
    @GetMapping("/")
    public String accueil(Model model) {
        Monitor monitor = currentUser.requireMonitor();
        MonitorPrincipal me = currentUser.requirePrincipal();

        if (!me.isPlusieursModules()) {
            return presences(model);
        }

        model.addAttribute("modules", me.getModules());
        // Lu sur la fiche et non sur le principal : juste apres une bascule, la
        // session porte encore l'ancien choix.
        model.addAttribute("moduleRetenu", monitor.getActiveModule());
        return "choix-module";
    }

    /**
     * L'accueil des presences : l'appel de son groupe.
     *
     * <p>Un administrateur sans groupe n'a pas d'appel a prendre — il est ici
     * pour gerer, et c'est l'administration qu'on lui ouvre.</p>
     */
    @GetMapping("/presences")
    public String presences(Model model) {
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

    /**
     * L'ancienne adresse du choix, gardee : elle a pu etre mise en favori, et
     * un signet casse pour un chemin qu'on vient de deplacer serait une facon
     * couteuse d'apprendre qu'il a bouge.
     */
    @GetMapping("/modules")
    public String modules() {
        return "redirect:/";
    }

    @GetMapping("/hors-ligne")
    public String offline() {
        return "hors-ligne";
    }

}
