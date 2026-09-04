package fr.clubsportif.presences.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDate;

/**
 * Filet de securite : les alertes sont normalement calculees a la validation
 * d'un appel, mais un passage hebdomadaire rattrape les seances validees
 * tardivement ou les seuils modifies entre-temps.
 */
@Component
public class AlertScheduler {

    private static final Logger log = LoggerFactory.getLogger(AlertScheduler.class);

    private final AlertService alertService;

    public AlertScheduler(AlertService alertService) {
        this.alertService = alertService;
    }

    /** Tous les lundis a 8h00. */
    @Scheduled(cron = "0 0 8 * * MON")
    public void weeklyReview() {
        log.info("Revue hebdomadaire des absences repetees");
        alertService.evaluateAll(LocalDate.now());
    }
}
