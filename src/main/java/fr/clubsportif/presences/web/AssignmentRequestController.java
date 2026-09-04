package fr.clubsportif.presences.web;

import fr.clubsportif.presences.domain.Monitor;
import fr.clubsportif.presences.domain.Role;
import fr.clubsportif.presences.repository.MonitorRepository;
import fr.clubsportif.presences.security.CurrentUser;
import fr.clubsportif.presences.service.MailService;
import jakarta.servlet.http.HttpSession;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Demande de rattachement, emise par un moniteur qui n'a pas encore de groupe.
 *
 * Sans ce chemin, un compte tout juste cree est dans une impasse : aucun ecran
 * ne lui sert a rien, et il n'a aucun moyen de signaler sa situation depuis
 * l'application.
 */
@Controller
public class AssignmentRequestController {

    private static final Logger log = LoggerFactory.getLogger(AssignmentRequestController.class);

    /** Marqueur de session : evite qu'un double clic parte deux fois. */
    private static final String ALREADY_SENT = "assignmentRequestSent";

    private final CurrentUser currentUser;
    private final MonitorRepository monitorRepository;
    private final MailService mailService;

    public AssignmentRequestController(CurrentUser currentUser,
                                       MonitorRepository monitorRepository,
                                       MailService mailService) {
        this.currentUser = currentUser;
        this.monitorRepository = monitorRepository;
        this.mailService = mailService;
    }

    @PostMapping("/rattachement")
    public String request(@RequestParam(value = "message", required = false) String note,
                          HttpSession session,
                          RedirectAttributes redirect) {

        Monitor monitor = currentUser.requireMonitor();

        if (monitor.getGroup() != null) {
            redirect.addFlashAttribute("info", "Vous etes deja rattache a un groupe.");
            return "redirect:/";
        }

        if (session.getAttribute(ALREADY_SENT) != null) {
            redirect.addFlashAttribute("info",
                    "Votre demande a deja ete transmise. Un administrateur vous rattachera prochainement.");
            return "redirect:/";
        }

        List<String> destinataires = administrators(monitor);
        if (destinataires.isEmpty()) {
            log.warn("Demande de rattachement de {} : aucun administrateur joignable", monitor.getEmail());
            redirect.addFlashAttribute("error",
                    "Aucun administrateur n'est joignable pour l'instant. Contactez directement votre club.");
            return "redirect:/";
        }

        // L'accuse d'envoi est produit par MailService : ce message-ci porte le
        // sens de l'action, pas le resultat technique de l'envoi.
        mailService.sendAssignmentRequest(monitor, destinataires, note);
        session.setAttribute(ALREADY_SENT, Boolean.TRUE);

        redirect.addFlashAttribute("info",
                "Votre demande de rattachement a ete transmise aux administrateurs.");
        return "redirect:/";
    }

    /**
     * Administrateurs systeme, plus ceux du club du moniteur s'il en a deja un.
     * L'ensemble ordonne evite d'ecrire deux fois a la meme personne.
     */
    private List<String> administrators(Monitor requester) {
        Set<String> adresses = new LinkedHashSet<>();

        for (Monitor sysadmin : monitorRepository.findByRoleAndEnabledTrueOrderByLastNameAsc(Role.SYSADMIN)) {
            addIfUsable(adresses, sysadmin);
        }

        if (requester.getClub() != null) {
            for (Monitor admin : monitorRepository.findByClubAndRoleInOrderByLastNameAsc(
                    requester.getClub(), List.of(Role.CLUB_ADMIN, Role.SYSADMIN))) {
                addIfUsable(adresses, admin);
            }
        }

        adresses.remove(requester.getEmail());
        return new ArrayList<>(adresses);
    }

    private void addIfUsable(Set<String> adresses, Monitor monitor) {
        if (monitor.isEnabled() && monitor.getEmail() != null && !monitor.getEmail().isBlank()) {
            adresses.add(monitor.getEmail());
        }
    }
}
