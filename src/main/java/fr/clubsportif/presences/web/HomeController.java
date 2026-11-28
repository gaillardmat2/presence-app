package fr.clubsportif.presences.web;

import fr.clubsportif.presences.domain.Monitor;
import fr.clubsportif.presences.security.CurrentUser;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

/**
 * Point d'entree.
 *
 * <h2>L'accueil</h2>
 * La racine montre a chacun ce qu'il peut faire, en grandes tuiles : les
 * memes liens que le menu (voir {@link Navigation}), rien de plus. Sur grand
 * ecran, le menu est deja affiche a gauche : l'accueil n'y repete pas les
 * tuiles, il dit seulement bonjour.
 *
 * <h2>Les presences gardent leur adresse</h2>
 * {@code /presences} mene toujours a l'appel du groupe : les anciens favoris
 * et les liens des e-mails continuent de fonctionner.
 */
@Controller
public class HomeController {

    private final CurrentUser currentUser;

    public HomeController(CurrentUser currentUser) {
        this.currentUser = currentUser;
    }

    /** L'accueil : les tuiles du menu. Le menu lui-meme est fourni par GlobalModelAdvice. */
    @GetMapping("/")
    public String accueil() {
        currentUser.requirePrincipal();
        return "accueil";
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
