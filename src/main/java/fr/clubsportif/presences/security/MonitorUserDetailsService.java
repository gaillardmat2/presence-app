package fr.clubsportif.presences.security;

import fr.clubsportif.presences.domain.ClubMembership;
import fr.clubsportif.presences.domain.Monitor;
import fr.clubsportif.presences.repository.MonitorRepository;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;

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
        return new MonitorPrincipal(initialise(monitor));
    }

    /**
     * Recharge le principal a partir de l'identifiant, sans passer par l'e-mail :
     * un administrateur peut avoir change l'adresse entre-temps. Utilise a chaque
     * requete par {@link AccountChangeFilter} pour detecter les changements de
     * role, de groupe ou de club decides pendant la session.
     *
     * @return vide si le compte a disparu, a ete desactive, ou n'est plus active.
     */
    @Transactional(readOnly = true)
    public Optional<MonitorPrincipal> loadPrincipalById(Long id) {
        return monitorRepository.findById(id)
                .filter(Monitor::isEnabled)
                .filter(Monitor::isRegistered)
                .map(this::initialise)
                .map(MonitorPrincipal::new);
    }

    /**
     * Force le chargement des associations paresseuses utilisees par le principal.
     * Les appartenances en font partie : c'est d'elles que viennent desormais le
     * club, le groupe et le role.
     */
    private Monitor initialise(Monitor monitor) {
        for (ClubMembership membership : monitor.getMemberships()) {
            if (membership.getClub() != null) {
                membership.getClub().getName();
            }
            if (membership.getGroup() != null) {
                membership.getGroup().getName();
                if (membership.getGroup().getResponsibleMonitor() != null) {
                    membership.getGroup().getResponsibleMonitor().getId();
                }
            }
            // Les groupes encadres en plus, et leur responsable : le principal
            // les retient, il faut donc qu'ils soient charges avant que la
            // session ne se ferme.
            for (var extra : membership.getExtraGroups()) {
                extra.getName();
                if (extra.getResponsibleMonitor() != null) {
                    extra.getResponsibleMonitor().getId();
                }
            }
        }
        return monitor;
    }
}
