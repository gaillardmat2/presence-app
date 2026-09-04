package fr.clubsportif.presences.service;

import fr.clubsportif.presences.domain.AccountEvent;
import fr.clubsportif.presences.domain.Monitor;
import fr.clubsportif.presences.repository.AccountEventRepository;
import fr.clubsportif.presences.repository.MonitorRepository;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;

/**
 * Journal de compte : la trace, consultable sur le profil, de ce qui a change.
 *
 * Deux natures d'evenements y cohabitent, et la distinction compte pour le
 * lecteur :
 *   - {@code SELF} : ce que le moniteur a fait lui-meme, confirmation que
 *     l'enregistrement a bien eu lieu ;
 *   - {@code ADMIN} : ce qu'il a subi, decide par un administrateur.
 *
 * Ce journal ne remplace pas les messages a l'ecran, qui restent immediats ; il
 * leur survit.
 */
@Service
public class AccountJournal {

    /** Lignes conservees par moniteur. Au-dela, les plus anciennes sont purgees. */
    private static final int HISTORY_LIMIT = 50;

    /** Lignes affichees sur le profil. */
    public static final int DISPLAY_LIMIT = 15;

    private final AccountEventRepository repository;
    private final MonitorRepository monitorRepository;

    public AccountJournal(AccountEventRepository repository, MonitorRepository monitorRepository) {
        this.repository = repository;
        this.monitorRepository = monitorRepository;
    }

    /** Consigne une action faite par le moniteur lui-meme. */
    @Transactional
    public void recordOwn(Monitor monitor, String message) {
        record(monitor, AccountEvent.Origin.SELF, message);
    }

    /** Consigne un changement decide par un administrateur. */
    @Transactional
    public void recordAdmin(Monitor monitor, String message) {
        record(monitor, AccountEvent.Origin.ADMIN, message);
    }

    /** Variante par identifiant, pour les appelants qui n'ont pas l'entite. */
    @Transactional
    public void recordAdmin(Long monitorId, String message) {
        if (monitorId == null || message == null || message.isBlank()) {
            return;
        }
        save(monitorId, AccountEvent.Origin.ADMIN, message);
    }

    private void record(Monitor monitor, AccountEvent.Origin origin, String message) {
        if (monitor == null || monitor.getId() == null || message == null || message.isBlank()) {
            return;
        }
        save(monitor.getId(), origin, message);
    }

    private void save(Long monitorId, AccountEvent.Origin origin, String message) {
        AccountEvent event = new AccountEvent();
        event.setMonitorId(monitorId);
        event.setOrigin(origin);
        event.setMessage(message.length() > 300 ? message.substring(0, 300) : message);
        repository.save(event);
        purge(monitorId);
    }

    /**
     * Garde les {@value #HISTORY_LIMIT} lignes les plus recentes. La purge est
     * faite a l'ecriture plutot que par une tache planifiee : elle est
     * negligeable, et evite un mecanisme de plus a surveiller.
     */
    private void purge(Long monitorId) {
        if (repository.countByMonitorId(monitorId) <= HISTORY_LIMIT) {
            return;
        }
        List<AccountEvent> conserves = repository.findByMonitorIdOrderByCreatedAtDesc(
                monitorId, Limit.of(HISTORY_LIMIT));
        if (conserves.isEmpty()) {
            return;
        }
        Long plusAncienConserve = conserves.get(conserves.size() - 1).getId();
        repository.deleteByMonitorIdAndIdLessThan(monitorId, plusAncienConserve);
    }

    @Transactional(readOnly = true)
    public List<AccountEvent> recent(Monitor monitor) {
        if (monitor == null || monitor.getId() == null) {
            return List.of();
        }
        return repository.findByMonitorIdOrderByCreatedAtDesc(monitor.getId(), Limit.of(DISPLAY_LIMIT));
    }

    /**
     * Nombre d'evenements survenus depuis la derniere ouverture de l'ecran des
     * notifications. Alimente la pastille de la cloche, aux cotes des alertes.
     */
    @Transactional(readOnly = true)
    public long unseenCount(Monitor monitor) {
        if (monitor == null || monitor.getId() == null) {
            return 0;
        }
        Instant seenAt = monitor.getNotificationsSeenAt();
        return seenAt == null
                ? repository.countByMonitorId(monitor.getId())
                : repository.countByMonitorIdAndCreatedAtAfter(monitor.getId(), seenAt);
    }

    /**
     * Marque tout le journal comme lu. Appele a l'ouverture de l'ecran des
     * notifications, apres que la vue a retenu la date precedente : c'est elle
     * qui permet de distinguer les lignes neuves de celles deja vues.
     */
    @Transactional
    public void markSeen(Monitor monitor) {
        if (monitor == null || monitor.getId() == null) {
            return;
        }
        monitor.setNotificationsSeenAt(Instant.now());
        monitorRepository.save(monitor);
    }
}
