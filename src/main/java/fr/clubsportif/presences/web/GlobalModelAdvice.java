package fr.clubsportif.presences.web;

import fr.clubsportif.presences.domain.Alert;
import fr.clubsportif.presences.domain.Monitor;
import fr.clubsportif.presences.security.CurrentUser;
import fr.clubsportif.presences.security.MonitorPrincipal;
import fr.clubsportif.presences.service.AlertService;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ModelAttribute;

import java.util.List;
import java.util.Optional;

/**
 * Alimente toutes les vues : moniteur connecte, compteur de notifications et
 * alertes a afficher en pop-up des l'ouverture de l'application.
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
    public void addCommonAttributes(Model model) {
        Optional<MonitorPrincipal> principal = currentUser.principal();
        if (principal.isEmpty()) {
            return;
        }
        model.addAttribute("me", principal.get());

        Optional<Monitor> monitor = currentUser.monitor();
        if (monitor.isEmpty()) {
            return;
        }
        List<Alert> popups = alertService.pendingPopups(monitor.get());
        model.addAttribute("popupAlerts", popups);
        model.addAttribute("unreadAlerts", alertService.unreadCount(monitor.get()));
    }
}
