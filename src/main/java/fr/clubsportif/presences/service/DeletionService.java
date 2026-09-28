package fr.clubsportif.presences.service;

import fr.clubsportif.presences.domain.Backup;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.temporal.TemporalAdjusters;
import java.util.List;
import java.util.Locale;

/**
 * Effacement des presences sur une periode.
 *
 * <h2>Ce qui part, et ce qui reste</h2>
 * Partent les <strong>seances</strong> de la periode, les lignes de presence des
 * eleves et des moniteurs qui s'y rattachent, et les <strong>alertes non
 * traitees</strong> qui s'y rapportent — ces dernieres perdraient leur objet
 * puisque les absences qui les ont declenchees n'existeraient plus.
 *
 * Restent les eleves, les moniteurs, les groupes, les clubs, et les
 * <strong>alertes deja traitees</strong> : celles-la ne decrivent plus une
 * absence mais une famille contactee, c'est-a-dire du travail fait. L'effacement
 * d'une annee de presences n'a aucune raison de l'emporter.
 *
 * <h2>Le filet, avant le geste</h2>
 * Une sauvegarde d'origine {@link Backup.Origin#BEFORE_DELETION} est prise dans
 * la <strong>meme transaction</strong>, avant la premiere suppression. Si
 * l'effacement echoue, elle disparait avec lui ; s'il reussit, elle est la, et
 * la restauration sait remettre chaque ligne sous son ancien numero. C'est ce
 * qui rend l'operation acceptable : elle est defaite.
 */
@Service
public class DeletionService {

    private static final Logger log = LoggerFactory.getLogger(DeletionService.class);

    /** Granularite demandee. La date de reference designe la periode. */
    public enum Period {

        YEAR("l'annee"),
        MONTH("le mois"),
        WEEK("la semaine");

        private final String label;

        Period(String label) {
            this.label = label;
        }

        public String getLabel() {
            return label;
        }
    }

    /** La periode reellement visee, bornes comprises. */
    public record Scope(Period period, LocalDate from, LocalDate to, String label) {
    }

    /** Ce que l'effacement emporterait. Calcule sans rien ecrire. */
    public record DeletionPreview(Scope scope,
                                  int seances,
                                  int presencesEleves,
                                  int presencesMoniteurs,
                                  int alertes) {

        public int total() {
            return seances + presencesEleves + presencesMoniteurs + alertes;
        }

        public boolean isVide() {
            return total() == 0;
        }
    }

    /** Ce qui a ete efface, et la sauvegarde prise juste avant. */
    public record DeletionResult(Scope scope,
                                 int seances,
                                 int presencesEleves,
                                 int presencesMoniteurs,
                                 int alertes,
                                 Long backupId) {

        public int total() {
            return seances + presencesEleves + presencesMoniteurs + alertes;
        }
    }

    private static final DateTimeFormatter JOUR =
            DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.FRENCH);
    private static final DateTimeFormatter JOUR_COURT =
            DateTimeFormatter.ofPattern("d MMMM", Locale.FRENCH);
    private static final DateTimeFormatter MOIS =
            DateTimeFormatter.ofPattern("MMMM yyyy", Locale.FRENCH);

    private final JdbcTemplate jdbc;
    private final BackupService backupService;

    public DeletionService(JdbcTemplate jdbc, BackupService backupService) {
        this.jdbc = jdbc;
        this.backupService = backupService;
    }

    // --------------------------------------------------------------- periode

    /**
     * Traduit une granularite et une date quelconque en bornes explicites. La
     * semaine va du lundi au dimanche : c'est celle du calendrier belge, et elle
     * contient donc exactement une seance.
     */
    public Scope scope(Period period, LocalDate reference) {
        LocalDate jour = reference == null ? LocalDate.now() : reference;
        return switch (period) {
            case YEAR -> new Scope(period,
                    jour.withDayOfYear(1),
                    jour.withDayOfYear(jour.lengthOfYear()),
                    "l'annee " + jour.getYear());
            case MONTH -> new Scope(period,
                    jour.withDayOfMonth(1),
                    jour.withDayOfMonth(jour.lengthOfMonth()),
                    MOIS.format(jour));
            case WEEK -> {
                LocalDate lundi = jour.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
                LocalDate dimanche = lundi.plusDays(6);
                yield new Scope(period, lundi, dimanche,
                        "la semaine du " + JOUR_COURT.format(lundi) + " au " + JOUR.format(dimanche));
            }
        };
    }

    // ---------------------------------------------------------------- apercu

    @Transactional(readOnly = true)
    public DeletionPreview preview(Scope scope) {
        return new DeletionPreview(scope,
                compte("select count(*) from training_session where session_date between ? and ?", scope),
                compte("""
                        select count(*) from student_attendance a
                          join training_session s on s.id = a.session_id
                         where s.session_date between ? and ?
                        """, scope),
                compte("""
                        select count(*) from monitor_attendance a
                          join training_session s on s.id = a.session_id
                         where s.session_date between ? and ?
                        """, scope),
                compte(COMPTER_ALERTES, scope));
    }

    /*
     * Les alertes concernees. La date retenue est celle de la seance qui a
     * declenche l'alerte ; a defaut, celle de sa creation. « resolved_at is
     * null » est la definition de « non traitee » : une alerte resolue temoigne
     * d'un contact avec la famille, et ce temoignage n'est pas une presence.
     *
     * Les deux requetes sont ecrites en toutes lettres plutot que derivees l'une
     * de l'autre : un DELETE se relit, il ne se devine pas.
     */
    private static final String CRITERE_ALERTES = """
             where resolved_at is null
               and coalesce(trigger_date, cast(created_at as date)) between ? and ?
            """;

    private static final String COMPTER_ALERTES = "select count(*) from alert" + CRITERE_ALERTES;

    private static final String EFFACER_ALERTES = "delete from alert" + CRITERE_ALERTES;

    private int compte(String sql, Scope scope) {
        Integer n = jdbc.queryForObject(sql, Integer.class, scope.from(), scope.to());
        return n == null ? 0 : n;
    }

    // ----------------------------------------------------------- application

    /**
     * Efface la periode, apres avoir pris le filet. Tout tient dans une seule
     * transaction : la sauvegarde et les suppressions vivent ou meurent
     * ensemble, de sorte qu'un effacement partiel sans sauvegarde est impossible.
     */
    @Transactional
    public DeletionResult delete(Scope scope, String auteur) {
        DeletionPreview apercu = preview(scope);
        if (apercu.isVide()) {
            return new DeletionResult(scope, 0, 0, 0, 0, null);
        }

        Backup filet = backupService.create(Backup.Origin.BEFORE_DELETION, auteur);

        // Enfants avant parents : les presences referencent la seance.
        int eleves = jdbc.update("""
                delete from student_attendance
                 where session_id in (select id from training_session
                                       where session_date between ? and ?)
                """, scope.from(), scope.to());

        int moniteurs = jdbc.update("""
                delete from monitor_attendance
                 where session_id in (select id from training_session
                                       where session_date between ? and ?)
                """, scope.from(), scope.to());

        int alertes = jdbc.update(EFFACER_ALERTES, scope.from(), scope.to());

        int seances = jdbc.update(
                "delete from training_session where session_date between ? and ?",
                scope.from(), scope.to());

        log.warn("Effacement de {} par {} : {} seances, {} presences eleves, "
                        + "{} presences moniteurs, {} alertes. Sauvegarde {} prise avant.",
                scope.label(), auteur, seances, eleves, moniteurs, alertes, filet.getId());

        return new DeletionResult(scope, seances, eleves, moniteurs, alertes, filet.getId());
    }

    // -------------------------------------------------------- reinitialisation

    /** Ce que la remise a zero emporterait, et ce qui resterait. */
    public record ResetPreview(int clubs,
                               int groupes,
                               int eleves,
                               int seances,
                               int moniteurs,
                               int sysadmins) {

        public int total() {
            return clubs + groupes + eleves + seances + moniteurs;
        }

        /** Sans compte systeme actif, personne ne pourrait se reconnecter. */
        public boolean isSurCompte() {
            return sysadmins > 0;
        }
    }

    /** Ce qui a ete remis a zero, et le filet pris avant. */
    public record ResetResult(int lignes, int sysadmins, Long backupId) {
    }

    @Transactional(readOnly = true)
    public ResetPreview resetPreview() {
        return new ResetPreview(
                compteSimple("select count(*) from club"),
                compteSimple("select count(*) from training_group"),
                compteSimple("select count(*) from student"),
                compteSimple("select count(*) from training_session"),
                compteSimple("select count(*) from monitor where sysadmin = false"),
                compteSimple("select count(*) from monitor where sysadmin = true and enabled = true"));
    }

    private int compteSimple(String sql) {
        Integer n = jdbc.queryForObject(sql, Integer.class);
        return n == null ? 0 : n;
    }

    /**
     * Remise a zero : tout le contenu metier part, les comptes systeme restent.
     *
     * <p>C'est l'operation la plus destructrice de l'application, et la seule
     * dont l'interet est de <em>repartir</em> plutot que de nettoyer. Ce qui
     * survit est choisi pour qu'une reconnexion reste possible et que la base ne
     * soit pas nue : les administrateurs systeme avec leur mot de passe, les
     * reglages globaux — seuil d'alerte, durees de validite, qui sont de la
     * configuration et non des donnees — et bien sur les sauvegardes, sans
     * lesquelles il n'y aurait pas de retour en arriere.</p>
     *
     * <p>Partent en revanche les clubs, les groupes, les eleves, les seances,
     * les presences, les alertes, les destinataires, les appartenances, les
     * journaux de compte et les moniteurs non systeme. Les jetons d'invitation
     * et de reinitialisation partent aussi : ce sont des secrets a duree de vie
     * courte, et leur cle etrangere bloquerait de toute facon la suppression des
     * moniteurs.</p>
     */
    @Transactional
    public ResetResult reset(String auteur) {
        ResetPreview apercu = resetPreview();
        if (!apercu.isSurCompte()) {
            throw new IllegalStateException(
                    "Remise a zero refusee : aucun administrateur systeme actif ne pourrait se reconnecter.");
        }

        Backup filet = backupService.create(Backup.Origin.BEFORE_DELETION, auteur);

        // L'ordre est celui des cles etrangeres, enfants avant parents. La
        // reference de monitor vers club est coupee avant, sans quoi aucun club
        // ne pourrait partir.
        jdbc.update("update monitor set active_club_id = null");

        int lignes = 0;
        for (String suppression : List.of(
                "delete from student_attendance",
                "delete from monitor_attendance",
                // Les sondages, enfants avant parents. La cascade suffirait,
                // mais elle rendrait la liste incomplete a la lecture — et
                // c'est cette liste qu'on relit pour savoir ce qui est efface.
                "delete from survey_answer",
                "delete from survey_response",
                "delete from survey_participation",
                "delete from survey_question",
                "delete from survey",
                // Le vu de chacun avant les alertes : il les reference.
                "delete from alert_popup_seen",
                "delete from alert",
                "delete from alert_recipient",
                "delete from account_event",
                "delete from weekday_pass",
                // Le livre comptable part avec les clubs : il n'a pas de sens
                // sans eux, et sa cle etrangere les retiendrait.
                // Les pieces avant les mouvements : la cascade suffirait, mais
                // elle rendrait la liste incomplete a la lecture, et c'est
                // cette liste qu'on relit pour savoir ce qui est efface.
                // Les lignes bancaires avant les mouvements : elles les
                // referencent par le rapprochement.
                "delete from bank_csv_mapping",
                "delete from bank_transaction",
                "delete from bank_statement",
                "delete from cash_document",
                "delete from cash_entry",
                // Le solde d'ouverture, et le bareme des cotisations : tous
                // deux tiennent au club par leur cle etrangere.
                "delete from opening_balance",
                "delete from fee_rate",
                // Le module Cours, enfants d'abord. Aucune de ces tables n'a de
                // cascade vers club, training_group ou monitor : sans ces
                // lignes, la remise a zero tombait en 403 des qu'un seul cours
                // avait ete genere, et le message n'expliquait rien.
                "delete from cours_ligne",
                "delete from cours_seance",
                "delete from cours_technique_cle",
                "delete from cours_technique_attaque",
                "delete from cours_technique",
                "delete from cours_cle_finale",
                "delete from cours_attaque",
                "delete from cours_coherence",
                "delete from training_session",
                // Avant les eleves : la cascade suffirait, mais elle rendrait la
                // liste incomplete a la lecture, et c'est cette liste qu'on
                // relit pour savoir ce que la remise a zero efface.
                "delete from belt_change",
                "delete from cotisation_payee",
                // Les stages et le depot du CA : ils tiennent au club, et le
                // club part plus bas. Les participants avant les stages.
                "delete from club_event_participant",
                "delete from club_event",
                "delete from board_document",
                "delete from student",
                // Avant club_membership : la cascade de V28 suffirait, mais
                // c'est cette liste qu'on relit pour savoir ce que la remise a
                // zero efface, et une liste qui ment est pire qu'une liste
                // longue.
                "delete from monitor_extra_group",
                "delete from club_membership",
                // La cascade de V39 suffirait, mais c'est cette liste qu'on relit
                // pour savoir ce que la remise a zero efface.
                "delete from training_group_horaire",
                "delete from training_group",
                "delete from invitation_token",
                "delete from password_reset_token",
                "delete from monitor_photo where monitor_id in (select id from monitor where sysadmin = false)",
                "delete from monitor where sysadmin = false",
                "delete from club",
                // Les identites que plus aucune fiche ne reclame. En dernier :
                // tant qu'un moniteur ou un eleve les reference, la cle
                // etrangere refuse la suppression — et c'est tant mieux.
                """
                delete from person
                 where id not in (select person_id from monitor where person_id is not null)
                   and id not in (select person_id from student where person_id is not null)
                """)) {
            lignes += jdbc.update(suppression);
        }

        log.warn("REMISE A ZERO par {} : {} lignes supprimees, {} comptes systeme conserves. "
                        + "Sauvegarde {} prise avant.",
                auteur, lignes, apercu.sysadmins(), filet.getId());

        return new ResetResult(lignes, apercu.sysadmins(), filet.getId());
    }
}
