package fr.clubsportif.presences.service;

import fr.clubsportif.presences.domain.Backup;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Sauvegarde hebdomadaire.
 *
 * Le dimanche a 23h00 : apres le cours et apres la validation des appels, de
 * sorte que la semaine ecoulee soit complete dans la sauvegarde.
 *
 * L'instance gratuite s'endort faute de visites. Une tache planifiee ne
 * s'execute que si le service tourne a l'heure dite : c'est une raison de plus
 * de ne pas dependre de cette seule copie, et de garder le bouton manuel.
 */
@Component
public class BackupScheduler {

    private static final Logger log = LoggerFactory.getLogger(BackupScheduler.class);

    private final BackupService backupService;

    public BackupScheduler(BackupService backupService) {
        this.backupService = backupService;
    }

    @Scheduled(cron = "0 0 23 * * SUN")
    public void weeklyBackup() {
        log.info("Sauvegarde hebdomadaire des donnees");
        try {
            backupService.create(Backup.Origin.WEEKLY, null);
        } catch (RuntimeException e) {
            // Une sauvegarde qui echoue ne doit pas remonter jusqu'a interrompre
            // le planificateur : la trace suffit a la reprendre a la main.
            log.error("Sauvegarde hebdomadaire en echec", e);
        }
    }
}
