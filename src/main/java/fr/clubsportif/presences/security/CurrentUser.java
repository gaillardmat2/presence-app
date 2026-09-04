package fr.clubsportif.presences.security;

import fr.clubsportif.presences.domain.Monitor;
import fr.clubsportif.presences.repository.MonitorRepository;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

import java.util.Optional;

/** Acces au moniteur connecte depuis les services et les controleurs. */
@Component
public class CurrentUser {

    private final MonitorRepository monitorRepository;

    public CurrentUser(MonitorRepository monitorRepository) {
        this.monitorRepository = monitorRepository;
    }

    public Optional<MonitorPrincipal> principal() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !authentication.isAuthenticated()) {
            return Optional.empty();
        }
        Object principal = authentication.getPrincipal();
        if (principal instanceof MonitorPrincipal monitorPrincipal) {
            return Optional.of(monitorPrincipal);
        }
        return Optional.empty();
    }

    public Optional<Monitor> monitor() {
        return principal().map(MonitorPrincipal::getId).flatMap(monitorRepository::findById);
    }

    public Monitor requireMonitor() {
        return monitor().orElseThrow(() -> new IllegalStateException("Aucun moniteur connecte"));
    }

    public MonitorPrincipal requirePrincipal() {
        return principal().orElseThrow(() -> new IllegalStateException("Aucun moniteur connecte"));
    }
}
