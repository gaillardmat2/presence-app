package fr.clubsportif.presences.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Purge hebdomadaire du journal d'activite.
 *
 * <p>Chaque lundi a 3 h 00 (Europe/Brussels) : efface les lignes qui ne sont
 * pas une erreur et qui n'ont pas de code HTTP. Les erreurs, et toute ligne
 * porteuse d'un code HTTP, restent.</p>
 *
 * <p>Idempotent : un second passage le meme jour n'a plus rien a effacer.</p>
 */
@Component
public class ActivityLogScheduler {

    private static final Logger log = LoggerFactory.getLogger(ActivityLogScheduler.class);

    private final ActivityLogService activityLogService;

    public ActivityLogScheduler(ActivityLogService activityLogService) {
        this.activityLogService = activityLogService;
    }

    /** Lundi a 3 h 00, fuseau Europe/Brussels. */
    @Scheduled(cron = "0 0 3 * * MON", zone = "Europe/Brussels")
    public void purgeHebdomadaire() {
        log.info("Purge hebdomadaire du journal d'activite");
        try {
            activityLogService.purgeHebdomadaire();
        } catch (RuntimeException e) {
            log.error("Purge du journal d'activite en echec", e);
        }
    }
}
