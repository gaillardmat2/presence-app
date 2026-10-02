package fr.clubsportif.presences.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import fr.clubsportif.presences.domain.Backup;
import fr.clubsportif.presences.repository.BackupRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.sql.ResultSetMetaData;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.zip.GZIPOutputStream;

/**
 * Sauvegarde des donnees metier.
 *
 * <h2>Pourquoi du SQL et non des entites</h2>
 * Une sauvegarde doit pouvoir etre <strong>remise en place a l'identique</strong>,
 * identifiants compris. Or Hibernate, voyant un identifiant deja rempli, produit
 * une mise a jour et non une insertion : impossible de reinjecter une ligne
 * supprimee sous son ancien numero. On lit donc les tables telles quelles, et la
 * restauration les reecrira de meme.
 *
 * Le format retient, pour chaque table, le nom et le <em>type</em> de chaque
 * colonne. Ce sont ces types qui permettront a la restauration de rendre a
 * chaque valeur sa nature — une date lue comme du texte ne se reinsere pas dans
 * une colonne horodatee.
 *
 * <h2>Ce qui n'est pas sauvegarde</h2>
 * Les photos de profil, volumineuses et sans valeur historique ; les jetons
 * d'invitation et de reinitialisation, qui sont des secrets a duree de vie
 * courte ; et l'historique de Flyway, qui appartient au schema, pas aux donnees.
 */
@Service
public class BackupService {

    private static final Logger log = LoggerFactory.getLogger(BackupService.class);

    /**
     * Tables reprises, <strong>parents avant enfants</strong>. Cet ordre est
     * celui de la restauration : l'inverser ferait echouer les cles etrangeres.
     */
    static final List<String> TABLES = List.of(
            "club",
            // La signature des conventions. Une par club, et legere. Juste
            // apres club, qu'elle reference : sans elle, une base vide
            // restauree signerait des conventions muettes.
            "club_signature",
            // L'identite avant les fiches qui la portent : monitor et student
            // referencent person, et l'ordre inverse ferait echouer les cles.
            "person",
            "monitor",
            "training_group",
            // Les horaires propres a un jour. Juste apres le groupe : ils le
            // referencent, et une restauration qui les perdrait rendrait a tous
            // les jours le meme creneau, sans rien signaler.
            "training_group_horaire",
            "club_membership",
            // Les groupes encadres EN PLUS du rattachement. Apres
            // club_membership et training_group, qu'elle reference.
            //
            // Elle a manque a douze sauvegardes : creee sans colonne « id »,
            // elle etait refusee par la restauration, et l'oubli ne se voyait
            // nulle part — une table absente d'une sauvegarde n'apparait meme
            // pas dans le rapport. V29 lui a donne un identifiant pour qu'elle
            // redevienne une table ordinaire.
            "monitor_extra_group",
            "student",
            // Qui a paye sa cotisation, saison par saison. Apres student et
            // monitor, qu'elle reference.
            "cotisation_payee",
            "belt_change",
            "weekday_pass",
            // Le livre comptable. Apres monitor : chaque mouvement porte son
            // auteur, et l'ordre inverse ferait echouer la cle.
            //
            // Les PIECES JUSTIFICATIVES (cash_document) n'y sont pas, et c'est
            // une limite assumee : une sauvegarde est un JSON compresse stocke
            // dans la meme base, et y verser les factures de l'annee la ferait
            // grossir du double de leur poids. Le livre se restaure donc sans
            // ses pieces. Le club garde ses originaux — l'application est un
            // classeur commode, pas l'archive de reference.
            "cash_entry",
            // Le solde d'ouverture. Apres club et monitor, qu'il reference.
            // Il ne se recalcule pas : perdu, il faudrait retrouver un extrait
            // bancaire vieux d'un an pour le ressaisir.
            "opening_balance",
            // Le bareme des cotisations. Apres club et monitor, qu'il
            // reference. Les VERSEMENTS, eux, sont deja dans cash_entry : une
            // cotisation encaissee est une ligne du livre, pas une table a
            // part.
            "fee_rate",
            // Les extraits bancaires : du texte, leger, et la moitie de la
            // preuve. Contrairement aux pieces justificatives, rien n'empeche
            // de les sauvegarder.
            "bank_statement",
            "bank_transaction",
            // Le reglage des colonnes CSV : trois lignes de configuration
            // qu'il serait penible de refaire apres une restauration.
            "bank_csv_mapping",
            "training_session",
            "student_attendance",
            "monitor_attendance",
            // Les sondages. Parents avant enfants, et apres club et monitor.
            //
            // survey_participation est sauvegardee comme le reste : elle ne dit
            // QUE « cette personne a participe », sans lien vers sa reponse.
            // L'omettre pour « proteger l'anonymat » n'aurait rien protege — il
            // n'y a rien a y lire — et aurait rouvert, apres restauration, des
            // sondages ou chacun aurait pu repondre une seconde fois.
            "survey",
            "survey_question",
            "survey_response",
            "survey_answer",
            "survey_participation",
            "alert",
            // Le vu de chacun, apres alert et monitor : il les reference.
            "alert_popup_seen",
            "alert_recipient",
            "account_event",
            // Le vocabulaire comptable ajoute par le sysadmin. Il manquait
            // depuis sa creation : une restauration rendait une base ou les
            // sous-categories ajoutees apres coup avaient disparu, et les
            // mouvements qui s'y rattachaient se retrouvaient sans ligne de
            // plan. Signale par outils/verif-sauvegarde.py.
            "plan_comptable_line",
            // Le module Cours. Apres club, training_group et monitor, qu'il
            // reference. Sans ces six lignes, une restauration rendrait une base
            // ou le programme technique et tous les cours de la saison auraient
            // disparu — sans que le rapport de restauration le signale.
            "cours_attaque",
            "cours_cle_finale",
            "cours_technique",
            "cours_technique_attaque",
            "cours_technique_cle",
            "cours_seance",
            "cours_ligne",
            "cours_coherence",
            // Les stages et leurs participants. Apres club, student et monitor,
            // qu'ils referencent. Le DEPOT DU CA n'y est pas, et c'est la meme
            // limite assumee que pour les pieces justificatives : une sauvegarde
            // est un JSON stocke dans la meme base, et y verser les documents la
            // ferait grossir de leur poids a chaque prise. Voir
            // outils/verif-sauvegarde.py, ou l'exclusion est ecrite.
            "club_event",
            "club_event_participant",
            "system_setting");

    /** Sauvegardes conservees. Au-dela, les plus anciennes sont effacees. */
    private static final int KEEP = 12;

    private final JdbcTemplate jdbc;
    private final BackupRepository repository;
    private final ObjectMapper mapper = new ObjectMapper();

    public BackupService(JdbcTemplate jdbc, BackupRepository repository) {
        this.jdbc = jdbc;
        this.repository = repository;
    }

    @Transactional(readOnly = true)
    public List<BackupRepository.Summary> list() {
        return repository.findAllByOrderByCreatedAtDesc();
    }

    @Transactional(readOnly = true)
    public Backup require(Long id) {
        return repository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Sauvegarde introuvable"));
    }

    /**
     * Prend une sauvegarde de l'ensemble des tables metier.
     *
     * @param origin ce qui l'a declenchee
     * @param author nom de l'auteur, ou null pour la tache hebdomadaire
     */
    @Transactional
    public Backup create(Backup.Origin origin, String author) {
        ObjectNode racine = mapper.createObjectNode();
        racine.put("version", 1);
        racine.put("prisLe", Instant.now().toString());

        ArrayNode tables = racine.putArray("tables");
        int lignes = 0;

        for (String table : TABLES) {
            ObjectNode noeud = tables.addObject();
            noeud.put("table", table);
            lignes += lireTable(table, noeud);
        }

        String json = racine.toString();
        byte[] compresse = compresser(json);

        Backup backup = new Backup();
        backup.setOrigin(origin);
        backup.setLabel(libelle(origin, lignes));
        backup.setContent(compresse);
        backup.setRowCount(lignes);
        backup.setSizeBytes(json.getBytes(StandardCharsets.UTF_8).length);
        backup.setCreatedBy(author);
        repository.save(backup);

        log.info("Sauvegarde {} : {} lignes, {} Ko compresses",
                origin, lignes, compresse.length / 1024);

        purger();
        return backup;
    }

    /**
     * Remet dans la base une sauvegarde telechargee.
     *
     * <p>Elle n'est pas restauree ici : elle redevient une sauvegarde ordinaire,
     * qui passera par l'apercu et la confirmation comme les autres. Le fichier
     * est verifie avant d'etre accepte — un JSON qui n'a pas la forme attendue
     * ne doit pas attendre l'ecran de restauration pour se signaler.</p>
     *
     * @throws IllegalArgumentException si le fichier n'est pas une sauvegarde
     */
    @Transactional
    public Backup importer(String json, String auteur) {
        if (json == null || json.isBlank()) {
            throw new IllegalArgumentException("Fichier vide");
        }
        JsonNode racine;
        try {
            racine = mapper.readTree(json);
        } catch (com.fasterxml.jackson.core.JsonProcessingException e) {
            throw new IllegalArgumentException("Ce fichier n'est pas du JSON lisible");
        }
        JsonNode tables = racine.get("tables");
        if (!racine.hasNonNull("version") || tables == null || !tables.isArray() || tables.isEmpty()) {
            throw new IllegalArgumentException(
                    "Ce fichier n'a pas la forme d'une sauvegarde de l'application");
        }

        int lignes = 0;
        for (JsonNode table : tables) {
            JsonNode nom = table.get("table");
            JsonNode colonnes = table.get("colonnes");
            JsonNode contenu = table.get("lignes");
            if (nom == null || colonnes == null || !colonnes.isArray()
                    || contenu == null || !contenu.isArray()) {
                throw new IllegalArgumentException(
                        "Sauvegarde incomplete : la table « " + (nom == null ? "?" : nom.asText())
                                + " » n'a pas la forme attendue");
            }
            lignes += contenu.size();
        }

        Backup backup = new Backup();
        backup.setOrigin(Backup.Origin.IMPORTED);
        backup.setLabel(libelle(Backup.Origin.IMPORTED, lignes));
        backup.setContent(compresser(json));
        backup.setRowCount(lignes);
        backup.setSizeBytes(json.getBytes(StandardCharsets.UTF_8).length);
        backup.setCreatedBy(auteur);
        repository.save(backup);
        log.info("Sauvegarde importee par {} : {} lignes", auteur, lignes);
        // Pas de purge ici : une archive qu'on vient de televerser est
        // precisement celle qu'on ne veut pas voir chassee par la rotation.
        return backup;
    }

    /** Le JSON lisible d'une sauvegarde, decompresse. */
    public String json(Backup backup) {
        return decompresser(backup.getContent());
    }

    /**
     * Lit une table entiere : ses colonnes avec leur type, puis ses lignes sous
     * forme de tableaux de valeurs.
     */
    private int lireTable(String table, ObjectNode noeud) {
        ArrayNode colonnes = noeud.putArray("colonnes");
        ArrayNode lignes = noeud.putArray("lignes");

        Integer compte = jdbc.query("select * from " + table, rs -> {
            ResultSetMetaData meta = rs.getMetaData();
            int largeur = meta.getColumnCount();

            for (int i = 1; i <= largeur; i++) {
                ObjectNode colonne = colonnes.addObject();
                colonne.put("nom", meta.getColumnLabel(i).toLowerCase());
                colonne.put("type", meta.getColumnTypeName(i).toLowerCase());
            }

            int n = 0;
            while (rs.next()) {
                ArrayNode ligne = lignes.addArray();
                for (int i = 1; i <= largeur; i++) {
                    ecrire(ligne, rs.getObject(i));
                }
                n++;
            }
            return n;
        });
        return compte == null ? 0 : compte;
    }

    /**
     * Ecrit une valeur sous une forme qui traverse le JSON sans perte. Les dates
     * et horodatages passent en texte normalise ; leur type reel est conserve a
     * cote, dans la description des colonnes.
     */
    private void ecrire(ArrayNode ligne, Object valeur) {
        switch (valeur) {
            case null -> ligne.addNull();
            case java.sql.Timestamp t -> ligne.add(t.toInstant().toString());
            case java.sql.Date d -> ligne.add(d.toLocalDate().toString());
            case java.sql.Time t -> ligne.add(t.toLocalTime().toString());
            case Instant i -> ligne.add(i.toString());
            case LocalDate d -> ligne.add(d.toString());
            case LocalTime t -> ligne.add(t.toString());
            case byte[] octets -> ligne.add(java.util.Base64.getEncoder().encodeToString(octets));
            case Boolean b -> ligne.add(b);
            case Integer n -> ligne.add(n);
            case Long n -> ligne.add(n);
            case Double n -> ligne.add(n);
            case java.math.BigDecimal n -> ligne.add(n);
            case String s -> ligne.add(s);
            default -> ligne.add(valeur.toString());
        }
    }

    private String libelle(Backup.Origin origin, int lignes) {
        return switch (origin) {
            case WEEKLY -> "Sauvegarde hebdomadaire — " + lignes + " lignes";
            case MANUAL -> "Sauvegarde manuelle — " + lignes + " lignes";
            case BEFORE_DELETION -> "Avant effacement — " + lignes + " lignes";
            case IMPORTED -> "Importée — " + lignes + " lignes";
        };
    }

    /**
     * Ne garde que les {@value #KEEP} sauvegardes les plus recentes. Elles vivent
     * dans la meme base que les donnees : les laisser s'accumuler la ferait
     * grossir sans fin, sur une offre ou la place est comptee.
     */
    private void purger() {
        List<BackupRepository.Summary> toutes = repository.findAllByOrderByCreatedAtDesc();
        // Les archives IMPORTEES echappent a la rotation : on les a televersees
        // exprès, souvent pour remettre en place un club supprime, et les voir
        // chassees par la sauvegarde hebdomadaire suivante serait le contraire
        // de ce qu'on attend d'elles. Elles se suppriment a la main.
        purger(toutes, s -> s.getOrigin() == Backup.Origin.WEEKLY
                || s.getOrigin() == Backup.Origin.MANUAL);
        purger(toutes, s -> s.getOrigin() == Backup.Origin.BEFORE_DELETION);
    }

    /**
     * Les deux familles sont plafonnees separement. Comptees ensemble, une
     * serie d'effacements chasserait tout l'historique hebdomadaire en une
     * seance — exactement l'inverse de ce que ces filets sont censes faire.
     */
    private void purger(List<BackupRepository.Summary> toutes,
                        java.util.function.Predicate<BackupRepository.Summary> famille) {
        List<BackupRepository.Summary> lot = toutes.stream().filter(famille).toList();
        for (int i = KEEP; i < lot.size(); i++) {
            repository.deleteById(lot.get(i).getId());
        }
    }

    private byte[] compresser(String json) {
        try {
            ByteArrayOutputStream sortie = new ByteArrayOutputStream();
            try (GZIPOutputStream gzip = new GZIPOutputStream(sortie)) {
                gzip.write(json.getBytes(StandardCharsets.UTF_8));
            }
            return sortie.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException("Compression de la sauvegarde impossible", e);
        }
    }

    private String decompresser(byte[] compresse) {
        try (var gzip = new java.util.zip.GZIPInputStream(new java.io.ByteArrayInputStream(compresse))) {
            return new String(gzip.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException("Lecture de la sauvegarde impossible", e);
        }
    }
}
