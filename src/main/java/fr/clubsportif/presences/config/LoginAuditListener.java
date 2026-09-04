package fr.clubsportif.presences.config;

import fr.clubsportif.presences.repository.MonitorRepository;
import fr.clubsportif.presences.security.MonitorPrincipal;
import org.springframework.context.event.EventListener;
import org.springframework.security.authentication.event.AuthenticationSuccessEvent;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;

/** Met a jour la date de derniere connexion du moniteur. */
@Component
public class LoginAuditListener {

    private final MonitorRepository monitorRepository;

    public LoginAuditListener(MonitorRepository monitorRepository) {
        this.monitorRepository = monitorRepository;
    }

    @EventListener
    @Transactional
    public void onAuthenticationSuccess(AuthenticationSuccessEvent event) {
        Object principal = event.getAuthentication().getPrincipal();
        if (principal instanceof MonitorPrincipal monitorPrincipal) {
            monitorRepository.findById(monitorPrincipal.getId())
                    .ifPresent(monitor -> monitor.setLastLoginAt(Instant.now()));
        }
    }
}
