package fr.clubsportif.presences.web;

import fr.clubsportif.presences.domain.AppModule;
import fr.clubsportif.presences.domain.Monitor;
import fr.clubsportif.presences.repository.MonitorRepository;
import fr.clubsportif.presences.security.AccountChangeFilter;
import fr.clubsportif.presences.security.CurrentUser;
import fr.clubsportif.presences.security.MonitorPrincipal;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

/**
 * Le choix du module, et la bascule de l'un a l'autre.
 *
 * <h2>Pourquoi un ecran de choix et pas un menu</h2>
 * Les presences et la comptabilite ne se ressemblent pas : on ouvre l'une avant
 * un cours, l'autre en fin de trimestre, et jamais dans le meme etat d'esprit.
 * Les fondre dans une seule barre de navigation aurait donne un menu que
 * personne ne lit en entier. La porte d'entree pose donc la question une fois,
 * et l'en-tete garde la bascule a portee.
 *
 * <h2>Le choix est retenu sur le compte</h2>
 * Comme le club actif, et pour la meme raison : le filtre de securite recharge
 * le moniteur par identifiant, sans acces a la session. Retenu en session, le
 * module serait perdu a la premiere reconnexion — et un tresorier retomberait
 * chaque matin sur la feuille d'appel.
 */
@Controller
public class ModuleSwitchController {

    private final CurrentUser currentUser;
    private final MonitorRepository monitorRepository;

    public ModuleSwitchController(CurrentUser currentUser, MonitorRepository monitorRepository) {
        this.currentUser = currentUser;
        this.monitorRepository = monitorRepository;
    }

    /**
     * L'ecran de choix. Sans acces a la comptabilite, il n'y a rien a choisir :
     * on entre directement dans les presences plutot que de montrer une porte
     * unique.
     */
    @GetMapping("/modules")
    public String choix(Model model) {
        MonitorPrincipal me = currentUser.requirePrincipal();
        if (!me.isComptabiliteOuverte()) {
            return "redirect:/";
        }
        model.addAttribute("modules", me.getModules());
        return "choix-module";
    }

    @PostMapping("/module")
    public String basculer(@RequestParam("module") String nom,
                           @RequestParam(value = "retour", required = false) String retour,
                           HttpServletRequest request) {

        AppModule module = AppModule.parse(nom);
        if (module == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Module inconnu");
        }

        Monitor monitor = currentUser.requireMonitor();
        MonitorPrincipal me = currentUser.requirePrincipal();
        if (!me.canUse(module)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Ce module ne vous est pas ouvert");
        }

        monitor.setActiveModule(module);
        monitorRepository.save(monitor);

        // Le principal en session porte encore l'ancien module : le filtre le
        // rafraichira a la requete suivante. Ce marqueur lui dit de le faire en
        // silence — la personne sait ce qu'elle vient de faire.
        request.getSession().setAttribute(AccountChangeFilter.SELF_SWITCH_ATTRIBUTE, Boolean.TRUE);

        return "redirect:" + destination(module, retour);
    }

    /** N'accepte qu'une redirection interne ; a defaut, l'accueil du module. */
    private String destination(AppModule module, String retour) {
        if (retour != null && retour.startsWith("/") && !retour.startsWith("//")) {
            return retour;
        }
        return module.getHome();
    }
}
