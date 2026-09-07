package fr.clubsportif.presences.web;

import fr.clubsportif.presences.security.CurrentUser;
import fr.clubsportif.presences.security.MonitorPrincipal;
import fr.clubsportif.presences.service.ModuleService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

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
 * <h2>Ou vit la regle</h2>
 * Dans {@link ModuleService}, et non ici : la bascule part aussi de la fin d'un
 * enregistrement, quand on sauve ce qu'on avait commence avant de changer de
 * cote. Deux copies de la meme verification auraient fini par diverger.
 */
@Controller
public class ModuleSwitchController {

    private final CurrentUser currentUser;
    private final ModuleService modules;

    public ModuleSwitchController(CurrentUser currentUser, ModuleService modules) {
        this.currentUser = currentUser;
        this.modules = modules;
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
        return "redirect:" + modules.basculer(nom, retour, request);
    }
}
