package fr.clubsportif.presences.service;

import fr.clubsportif.presences.domain.AppModule;
import fr.clubsportif.presences.domain.Monitor;
import fr.clubsportif.presences.repository.MonitorRepository;
import fr.clubsportif.presences.security.AccountChangeFilter;
import fr.clubsportif.presences.security.CurrentUser;
import fr.clubsportif.presences.security.MonitorPrincipal;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Changer de module.
 *
 * <h2>Pourquoi ce service existe</h2>
 * La bascule n'a plus un seul point de depart. Elle part de l'en-tete, mais
 * aussi de la <strong>fin d'un enregistrement</strong> : on enregistre ce qu'on
 * avait commence, puis on bascule. Deux copies de la meme regle auraient fini
 * par diverger — l'une verifiant que le module est ouvert, l'autre l'oubliant.
 */
@Service
public class ModuleService {

    private final CurrentUser currentUser;
    private final MonitorRepository monitorRepository;

    public ModuleService(CurrentUser currentUser, MonitorRepository monitorRepository) {
        this.currentUser = currentUser;
        this.monitorRepository = monitorRepository;
    }

    /**
     * Retient le module sur le compte et rend l'adresse ou aller.
     *
     * @param demande le nom du module, tel qu'il arrive du formulaire
     * @param retour  une redirection interne souhaitee, ou null pour l'accueil
     *                du module
     * @return l'adresse de redirection
     */
    @Transactional
    public String basculer(String demande, String retour, HttpServletRequest request) {
        AppModule module = AppModule.parse(demande);
        if (module == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Module inconnu");
        }

        MonitorPrincipal me = currentUser.requirePrincipal();
        if (!me.canUse(module)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Ce module ne vous est pas ouvert");
        }

        Monitor monitor = currentUser.requireMonitor();
        monitor.setActiveModule(module);
        monitorRepository.save(monitor);

        // Le principal en session porte encore l'ancien module : le filtre le
        // rafraichira a la requete suivante. Ce marqueur lui dit de le faire en
        // silence — la personne sait ce qu'elle vient de faire.
        request.getSession().setAttribute(AccountChangeFilter.SELF_SWITCH_ATTRIBUTE, Boolean.TRUE);

        return interne(retour) ? retour : module.getHome();
    }

    /**
     * Une bascule demandee <em>en plus</em> d'autre chose : le parametre peut
     * etre absent, et son absence n'est pas une erreur.
     *
     * @return l'adresse du module, ou null si aucune bascule n'etait demandee
     */
    @Transactional
    public String basculerSiDemande(String demande, HttpServletRequest request) {
        if (demande == null || demande.isBlank()) {
            return null;
        }
        // Depuis le menu, la demande est la page ou l'on allait (« /eleves ») :
        // la saisie est enregistree, puis on y va. Seule une adresse interne
        // est suivie — jamais un autre site.
        if (demande.startsWith("/")) {
            return interne(demande) ? demande : null;
        }
        return basculer(demande, null, request);
    }

    /** N'accepte qu'une redirection interne. */
    private boolean interne(String retour) {
        return fr.clubsportif.presences.web.Redirections.interne(retour);
    }
}
