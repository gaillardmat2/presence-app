package fr.clubsportif.presences.security;

import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Pose la cle de chiffrement au demarrage, avant toute lecture d'entite.
 *
 * <h2>Refuser de demarrer plutot qu'ecrire en clair</h2>
 * Si la cle manque en production, l'application <strong>ne demarre pas</strong>.
 * Le repli tentant — « pas de cle, on ecrit en clair » — est precisement le
 * pire : tout continuerait de fonctionner, personne ne remarquerait rien, et
 * des IBAN s'accumuleraient en clair dans une base qu'on croit chiffree. Un
 * demarrage qui echoue avec un message explicite se corrige en deux minutes ;
 * une base a moitie chiffree se decouvre des mois plus tard.
 *
 * <p>Hors production — developpement local, tests — l'absence de cle est
 * toleree et signalee : on ne va pas exiger un secret pour lancer l'application
 * sur un poste, et la base H2 de developpement ne contient rien de reel.</p>
 *
 * <h2>Sur l'ordre, une precision honnete</h2>
 * Ce {@code @PostConstruct} s'execute a la creation de ce bean, et rien ne
 * garantit formellement qu'aucun autre bean ne lise un moniteur avant lui —
 * une annotation d'ordre ne changerait rien, elle ne classe pas l'initialisation
 * des beans. Ce qui tient aujourd'hui, c'est qu'aucun composant ne lit de
 * moniteur a l'initialisation : le seul qui en cree, {@code DataInitializer},
 * est un {@code CommandLineRunner}, donc posterieur au contexte. Le filet reste
 * {@link Coffre} lui-meme, qui leve plutot que d'ecrire en clair si la cle
 * manquait.
 */
@Component
public class CoffreInitialiseur {

    private static final Logger log = LoggerFactory.getLogger(CoffreInitialiseur.class);

    private final String cle;
    private final boolean production;

    public CoffreInitialiseur(@Value("${app.crypto.key:}") String cle,
                              @Value("${spring.profiles.active:}") String profils) {
        this.cle = cle;
        this.production = profils != null && profils.contains("prod");
    }

    @PostConstruct
    void poser() {
        if (cle != null && !cle.isBlank()) {
            Coffre.ouvrir(cle);
            log.info("Chiffrement des donnees sensibles actif (AES-256-GCM).");
            return;
        }
        if (production) {
            throw new IllegalStateException(
                    "APP_CRYPTO_KEY est absente. Elle est obligatoire en production : sans elle, "
                            + "les IBAN et les indemnites seraient ecrits en clair. "
                            + "Generer une cle : openssl rand -base64 32");
        }
        log.warn("APP_CRYPTO_KEY absente : les donnees sensibles resteront EN CLAIR. "
                + "Acceptable en developpement, jamais en production.");
    }
}
