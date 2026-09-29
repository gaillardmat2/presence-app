package fr.clubsportif.presences.web;

import fr.clubsportif.presences.service.ModuleService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/**
 * La bascule d'un module a l'autre.
 *
 * <h2>Pourquoi un ecran de choix et pas un menu</h2>
 * Les presences, la comptabilite et les sondages ne se ressemblent pas : on
 * ouvre l'une avant un cours, l'autre en fin de trimestre, la troisieme quand on
 * a une question a poser — jamais dans le meme etat d'esprit. Les fondre dans
 * une seule barre de navigation aurait donne un menu que personne ne lit en
 * entier. L'accueil pose donc la question a l'arrivee, et l'en-tete garde la
 * bascule a portee.
 *
 * <h2>Ou vit la regle</h2>
 * Dans {@link ModuleService}, et non ici : la bascule part aussi de la fin d'un
 * enregistrement, quand on sauve ce qu'on avait commence avant de changer de
 * cote. Deux copies de la meme verification auraient fini par diverger.
 */
@Controller
public class ModuleSwitchController {

    private final ModuleService modules;

    public ModuleSwitchController(ModuleService modules) {
        this.modules = modules;
    }

    // L'ecran de choix vit desormais a la racine, dans HomeController : c'est
    // l'accueil. Le garder ici en double aurait donne deux routes pour le meme
    // ecran — et Spring refuse de demarrer sur deux methodes qui reclament la
    // meme adresse.

    @PostMapping("/module")
    public String basculer(@RequestParam(value = "module", required = false) String nom,
                           @RequestParam(value = "retour", required = false) String retour,
                           HttpServletRequest request,
                           RedirectAttributes redirect) {
        // Sans « module », Spring repondait 400 (parametre requis manquant).
        // Cela arrivait quand un script desactivait le bouton submit avant
        // l'envoi : le name=value du bouton ne partait plus — tant depuis
        // l'accueil (cartes) que depuis la barre de contexte. On redirige
        // plutot que de laisser une page d'erreur.
        if (nom == null || nom.isBlank()) {
            redirect.addFlashAttribute("error",
                    "Choisissez une application pour continuer.");
            String repli = Redirections.cheminReferer(request);
            return "redirect:" + Redirections.interneOu(repli, "/");
        }
        return "redirect:" + modules.basculer(nom, retour, request);
    }
}
