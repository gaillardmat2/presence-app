package fr.clubsportif.presences.web;

import fr.clubsportif.presences.domain.Alert;
import fr.clubsportif.presences.domain.Monitor;
import fr.clubsportif.presences.security.AccountChangeFilter;
import fr.clubsportif.presences.security.CurrentUser;
import fr.clubsportif.presences.security.MonitorPrincipal;
import fr.clubsportif.presences.service.AlertService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ModelAttribute;

import java.util.List;
import java.util.Optional;

/**
 * Alimente toutes les vues : moniteur connecte, compteur de notifications,
 * alertes a afficher en pop-up des l'ouverture de l'application, et message
 * signalant un changement de droits survenu pendant la session.
 */
@ControllerAdvice
public class GlobalModelAdvice {

    private final CurrentUser currentUser;
    private final AlertService alertService;

    public GlobalModelAdvice(CurrentUser currentUser, AlertService alertService) {
        this.currentUser = currentUser;
        this.alertService = alertService;
    }

    @ModelAttribute
    public void addCommonAttributes(Model model, HttpServletRequest request) {
        Optional<MonitorPrincipal> principal = currentUser.principal();
        if (principal.isEmpty()) {
            return;
        }
        model.addAttribute("me", principal.get());
        model.addAttribute("accountNotice", consumeAccountNotice(request));

        Optional<Monitor> monitor = currentUser.monitor();
        if (monitor.isEmpty()) {
            return;
        }
        List<Alert> popups = alertService.pendingPopups(monitor.get());
        model.addAttribute("popupAlerts", popups);
        model.addAttribute("unreadAlerts", alertService.unreadCount(monitor.get()));
    }

    /**
     * Recupere le message depose par {@link AccountChangeFilter} et le retire de
     * la session pour qu'il ne s'affiche qu'une fois.
     *
     * Uniquement sur les GET : les POST se terminent par une redirection, sans
     * rien afficher. Consommer le message la ferait disparaitre sans que
     * personne ne l'ait lu.
     */
    private String consumeAccountNotice(HttpServletRequest request) {
        HttpSession session = request.getSession(false);
        if (session == null) {
            return null;
        }
        Object notice = session.getAttribute(AccountChangeFilter.NOTICE_ATTRIBUTE);
        if (notice == null) {
            return null;
        }
        if ("GET".equalsIgnoreCase(request.getMethod())) {
            session.removeAttribute(AccountChangeFilter.NOTICE_ATTRIBUTE);
            return notice.toString();
        }
        return null;
    }
}
