package fr.clubsportif.presences.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * La releve nocturne de la boite mail bancaire.
 *
 * <p>A 4h30 : les banques deposent leurs fichiers la nuit, et l'heure est assez
 * creuse pour qu'une instance endormie qui se reveille ne gene personne.</p>
 *
 * <p>L'instance gratuite s'endort faute de visites, et une tache planifiee ne
 * s'execute que si le service tourne a l'heure dite. C'est pourquoi le bouton
 * « Relever maintenant » existe a l'ecran : il ne double pas la tache, il la
 * rattrape.</p>
 */
@Component
public class BankMailboxScheduler {

    private static final Logger log = LoggerFactory.getLogger(BankMailboxScheduler.class);

    private final BankMailboxService boite;

    public BankMailboxScheduler(BankMailboxService boite) {
        this.boite = boite;
    }

    @Scheduled(cron = "0 30 4 * * *")
    public void releveNocturne() {
        if (!boite.isConfiguree()) {
            return;
        }
        try {
            boite.relever();
        } catch (RuntimeException e) {
            // relever() ne leve pas ; ce filet couvre l'imprevu, pour que le
            // planificateur ne s'arrete pas sur une releve.
            log.error("Releve nocturne de la boite bancaire en echec", e);
        }
    }
}
