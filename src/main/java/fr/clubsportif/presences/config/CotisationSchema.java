package fr.clubsportif.presences.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Flyway est coupe en developpement. Hibernate ajoute les colonnes neuves,
 * mais il ne retire pas le {@code NOT NULL} de {@code student_id} pose quand
 * la table ne connaissait que les eleves. Sans cela, marquer un moniteur sans
 * fiche eleve echoue sur une base deja creee.
 *
 * <p>En production, {@code V46} a deja fait le travail. Rejouer ces ordres ne
 * change rien : retirer une obligation deja absente, et remplir des colonnes
 * deja remplies, sont des operations vides.</p>
 */
@Component
class CotisationSchema {

    private static final Logger log = LoggerFactory.getLogger(CotisationSchema.class);

    CotisationSchema(JdbcTemplate jdbc) {
        try {
            jdbc.execute("alter table cotisation_payee alter column student_id drop not null");
            jdbc.execute("""
                    update cotisation_payee
                       set club_id = (
                           select g.club_id from student s
                             join training_group g on g.id = s.group_id
                            where s.id = cotisation_payee.student_id)
                     where club_id is null and student_id is not null
                    """);
            jdbc.execute("""
                    update cotisation_payee
                       set person_id = (
                           select s.person_id from student s
                            where s.id = cotisation_payee.student_id)
                     where person_id is null and student_id is not null
                    """);
        } catch (RuntimeException e) {
            // Premier demarrage : la table n'existe pas encore. Hibernate la
            // cree ensuite, deja nullable, d'apres l'entite.
            log.warn("Ajustement de cotisation_payee ignore : {}", e.getMessage());
        }
    }
}
