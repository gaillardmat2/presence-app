package fr.clubsportif.presences.security;

import fr.clubsportif.presences.domain.Monitor;
import fr.clubsportif.presences.repository.MonitorRepository;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class MonitorUserDetailsService implements UserDetailsService {

    private final MonitorRepository monitorRepository;

    public MonitorUserDetailsService(MonitorRepository monitorRepository) {
        this.monitorRepository = monitorRepository;
    }

    @Override
    @Transactional(readOnly = true)
    public UserDetails loadUserByUsername(String email) throws UsernameNotFoundException {
        Monitor monitor = monitorRepository.findByEmailIgnoreCase(email.trim())
                .orElseThrow(() -> new UsernameNotFoundException("Aucun compte pour " + email));
        if (!monitor.isRegistered()) {
            throw new UsernameNotFoundException("Compte non active");
        }
        // Force le chargement des associations utilisees par le principal.
        if (monitor.getClub() != null) {
            monitor.getClub().getName();
        }
        if (monitor.getGroup() != null) {
            monitor.getGroup().getName();
            if (monitor.getGroup().getResponsibleMonitor() != null) {
                monitor.getGroup().getResponsibleMonitor().getId();
            }
        }
        return new MonitorPrincipal(monitor);
    }
}
