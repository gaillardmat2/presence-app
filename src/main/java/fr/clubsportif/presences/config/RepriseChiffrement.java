package fr.clubsportif.presences.config;

import fr.clubsportif.presences.security.Coffre;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;

/**
 * REPRISE A USAGE UNIQUE — A SUPPRIMER APRES LE PREMIER DEPLOIEMENT.
 *
 * <h2>Ce qu'elle fait</h2>
 * Chiffre les indemnites horaires ecrites en clair avant que le chiffrement
 * n'existe (colonne {@code monitor.hourly_rate_cents}, livree par {@code V36}),
 * les recopie dans {@code hourly_rate_enc}, puis <strong>vide</strong> la
 * colonne d'origine — la laisser pleine annulerait tout le benefice de
 * l'operation.
 *
 * <h2>Pourquoi ce n'est pas une migration Flyway</h2>
 * Parce que la cle de chiffrement vit dans l'application, pas dans la base :
 * aucun SQL ne sait produire un AES-GCM avec une cle venue d'une variable
 * d'environnement. Et parce qu'une migration Flyway supprimee du projet fait
 * <strong>echouer la validation</strong> au demarrage suivant — Flyway compare
 * ce qu'il a applique a ce qu'il trouve, et s'alarme d'un trou. Une reprise
 * qu'on veut pouvoir effacer ne peut donc pas en etre une.
 *
 * <h2>Comment elle ne se rejoue jamais</h2>
 * Deux verrous, et ils ne font pas double emploi. Le premier est un drapeau en
 * base ({@code system_setting}), ecrit <em>dans la meme transaction</em> que
 * les mises a jour : si l'application redemarre au milieu, soit tout a ete
 * ecrit et le drapeau avec, soit rien ne l'a ete — jamais un demi-chiffrement.
 * Le second est la suppression de ce fichier au commit suivant. Le drapeau
 * survit a la suppression, de sorte que meme un retour en arriere malencontreux
 * ne rejouerait rien.
 *
 * <h2>Elle est sans effet sur une base deja reprise</h2>
 * Une valeur portant deja la marque {@code v1:} est ignoree, et une colonne
 * d'origine vide aussi. La relancer a la main ne ferait donc rien de mal — mais
 * ce n'est pas une raison pour la garder.
 */
@Component
public class RepriseChiffrement implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(RepriseChiffrement.class);

    /** Le drapeau. Change de nom a chaque reprise : une reprise, une cle. */
    private static final String DRAPEAU = "reprise.chiffrement.v37";

    private final JdbcTemplate jdbc;

    public RepriseChiffrement(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (dejaFaite()) {
            log.info("Reprise du chiffrement : deja effectuee, rien a faire.");
            return;
        }
        if (!Coffre.estOuvert()) {
            // Sans cle, chiffrer est impossible. On ne pose PAS le drapeau : la
            // reprise reste a faire, et se fera au demarrage ou la cle sera la.
            log.warn("Reprise du chiffrement : APP_CRYPTO_KEY absente, reprise reportee.");
            return;
        }

        // La colonne d'origine peut ne pas exister du tout : sur une base de
        // developpement creee par Hibernate, elle n'est plus mappee donc plus
        // creee. Il n'y a alors rien a reprendre, et surtout aucune raison
        // d'empecher l'application de demarrer.
        List<Map<String, Object>> aReprendre;
        try {
            aReprendre = jdbc.queryForList("""
                    select id, hourly_rate_cents
                      from monitor
                     where hourly_rate_cents is not null
                    """);
        } catch (org.springframework.dao.DataAccessException e) {
            log.info("Reprise du chiffrement : pas de colonne en clair a reprendre.");
            poserLeDrapeau(0);
            return;
        }

        int reprises = 0;
        for (Map<String, Object> ligne : aReprendre) {
            Long id = ((Number) ligne.get("id")).longValue();
            Number taux = (Number) ligne.get("hourly_rate_cents");
            if (taux == null) {
                continue;
            }
            // On n'ecrase pas une valeur chiffree deja presente : si les deux
            // colonnes sont remplies, la nouvelle fait foi. Ecraser reviendrait
            // a faire gagner la plus ancienne.
            String dejaChiffre = jdbc.queryForObject(
                    "select hourly_rate_enc from monitor where id = ?", String.class, id);
            if (dejaChiffre == null || dejaChiffre.isBlank()) {
                jdbc.update("update monitor set hourly_rate_enc = ? where id = ?",
                        Coffre.chiffrer(String.valueOf(taux.intValue())), id);
                reprises++;
            }
            jdbc.update("update monitor set hourly_rate_cents = null where id = ?", id);
        }

        poserLeDrapeau(reprises);
        log.info("Reprise du chiffrement terminee : {} indemnite(s) chiffree(s), "
                + "colonne en clair videe. Ce composant peut etre supprime du projet.", reprises);
    }

    private boolean dejaFaite() {
        Integer compte = jdbc.queryForObject(
                "select count(*) from system_setting where setting_key = ?", Integer.class, DRAPEAU);
        return compte != null && compte > 0;
    }

    private void poserLeDrapeau(int reprises) {
        jdbc.update("""
                insert into system_setting (setting_key, setting_value, description, updated_at)
                values (?, ?, ?, ?)
                """,
                DRAPEAU,
                String.valueOf(reprises),
                "Reprise unique : chiffrement des indemnites horaires (V37). Ne pas supprimer : "
                        + "c'est ce qui empeche la reprise de se rejouer.",
                // Un Timestamp, et non un Instant : la colonne est un
                // « timestamp » sans fuseau, et la conversion explicite evite
                // de dependre de ce que le pilote decide pour nous.
                java.sql.Timestamp.from(java.time.Instant.now()));
    }
}
