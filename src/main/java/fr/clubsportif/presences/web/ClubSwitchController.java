package fr.clubsportif.presences.web;

import fr.clubsportif.presences.domain.Monitor;
import fr.clubsportif.presences.repository.MonitorRepository;
import fr.clubsportif.presences.security.AccountChangeFilter;
import fr.clubsportif.presences.security.CurrentUser;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

/**
 * Changement de club actif.
 *
 * Un moniteur peut encadrer dans plusieurs clubs, avec un role different dans
 * chacun. Un seul est actif a la fois : tout l'ecran — appel, eleves, registre,
 * statistiques, droits — suit ce choix.
 *
 * Le club retenu est enregistre sur le compte plutot qu'en session : le filtre
 * de securite recharge le moniteur par identifiant, sans acces a la session, et
 * doit reconstruire le meme contexte.
 */
@Controller
public class ClubSwitchController {

    private final CurrentUser currentUser;
    private final MonitorRepository monitorRepository;

    public ClubSwitchController(CurrentUser currentUser, MonitorRepository monitorRepository) {
        this.currentUser = currentUser;
        this.monitorRepository = monitorRepository;
    }

    @PostMapping("/club-actif")
    public String switchClub(@RequestParam("club") Long clubId,
                             @RequestParam(value = "retour", required = false) String back,
                             HttpServletRequest request) {

        Monitor monitor = currentUser.requireMonitor();
        if (!monitor.belongsTo(clubId)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Vous n'appartenez pas a ce club");
        }
        monitor.setActiveClubId(clubId);
        monitorRepository.save(monitor);

        // Le principal en session porte encore l'ancien club : le filtre le
        // rafraichira a la requete suivante. Ce marqueur lui dit de le faire en
        // silence — le moniteur sait ce qu'il vient de faire.
        request.getSession().setAttribute(AccountChangeFilter.SELF_SWITCH_ATTRIBUTE, Boolean.TRUE);

        return "redirect:" + safe(back);
    }

    /** N'accepte qu'une redirection interne. */
    private String safe(String back) {
        return back != null && back.startsWith("/") && !back.startsWith("//") ? back : "/";
    }
}
