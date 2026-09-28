package fr.clubsportif.presences.service;

import fr.clubsportif.presences.domain.ActivityLog;
import fr.clubsportif.presences.repository.ActivityLogRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;

/**
 * Journal d'activite : enregistrement, consultation, export et purge.
 *
 * <p>La purge du lundi n'efface que les lignes ou {@code erreur} est faux et
 * {@code httpStatus} est nul. Une erreur, ou une ligne qui porte un code HTTP
 * (200 ou autre), est conservee.</p>
 */
@Service
public class ActivityLogService {

    private static final Logger log = LoggerFactory.getLogger(ActivityLogService.class);

    /** Fuseau utilise pour l'affichage et l'export CSV. */
    public static final ZoneId ZONE = ZoneId.of("Europe/Brussels");

    private static final DateTimeFormatter QUAND =
            DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm:ss").withZone(ZONE);

    private static final String BOM = "\uFEFF";
    private static final char SEP = ';';

    /** Longueur max du message stocke. */
    public static final int MESSAGE_MAX = 500;

    /** Longueur max du chemin stocke. */
    public static final int PATH_MAX = 300;

    /** Lignes affichees sur la page admin. */
    public static final int PAGE_SIZE = 200;

    private final ActivityLogRepository repository;

    public ActivityLogService(ActivityLogRepository repository) {
        this.repository = repository;
    }

    /**
     * Enregistre une ligne. Transaction autonome : un echec metier ne doit pas
     * annuler le journal, et inversement une ecriture de journal ne doit pas
     * faire echouer la reponse.
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void record(ActivityLog.Kind kind,
                       boolean erreur,
                       String message,
                       Integer httpStatus,
                       String httpMethod,
                       String path,
                       Long actorId,
                       String actorRole) {
        try {
            ActivityLog ligne = new ActivityLog();
            ligne.setKind(kind == null ? ActivityLog.Kind.INTERACTION : kind);
            ligne.setErreur(erreur);
            ligne.setMessage(tronquer(message == null || message.isBlank() ? "(sans message)" : message,
                    MESSAGE_MAX));
            ligne.setHttpStatus(httpStatus);
            ligne.setHttpMethod(tronquer(httpMethod, 10));
            ligne.setPath(tronquer(path, PATH_MAX));
            ligne.setActorId(actorId);
            ligne.setActorRole(tronquer(actorRole, 30));
            repository.save(ligne);
        } catch (RuntimeException e) {
            // Le journal ne doit jamais faire tomber la requete.
            log.warn("Impossible d'enregistrer une ligne du journal d'activite : {}", e.getMessage());
        }
    }

    @Transactional(readOnly = true)
    public List<ActivityLog> recent() {
        return repository.findAllByOrderByCreatedAtDesc(PageRequest.of(0, PAGE_SIZE));
    }

    @Transactional(readOnly = true)
    public List<ActivityLog> allForExport() {
        return repository.findAllByOrderByCreatedAtDesc(PageRequest.of(0, 10_000));
    }

    /**
     * Export CSV au format des autres exports de l'application : BOM UTF-8 et
     * separateur point-virgule.
     */
    @Transactional(readOnly = true)
    public String toCsv() {
        StringBuilder csv = new StringBuilder(BOM);
        entete(csv, "Date", "Nature", "Erreur", "Code HTTP", "Methode", "Chemin",
                "Acteur", "Role", "Message");
        for (ActivityLog ligne : allForExport()) {
            ligne(csv,
                    QUAND.format(ligne.getCreatedAt()),
                    ligne.getKind() == null ? "" : ligne.getKind().getLabel(),
                    ligne.isErreur() ? "oui" : "non",
                    ligne.getHttpStatus() == null ? "" : String.valueOf(ligne.getHttpStatus()),
                    nullToEmpty(ligne.getHttpMethod()),
                    nullToEmpty(ligne.getPath()),
                    ligne.getActorId() == null ? "" : String.valueOf(ligne.getActorId()),
                    nullToEmpty(ligne.getActorRole()),
                    nullToEmpty(ligne.getMessage()));
        }
        return csv.toString();
    }

    /**
     * Purge du lundi : idempotente. Retourne le nombre de lignes effacees.
     */
    @Transactional
    public int purgeHebdomadaire() {
        int n = repository.deletePurgeables();
        log.info("Purge du journal d'activite : {} ligne(s) effacee(s)", n);
        return n;
    }

    public static String tronquer(String valeur, int max) {
        if (valeur == null) {
            return null;
        }
        String v = valeur.trim();
        if (v.length() <= max) {
            return v;
        }
        return v.substring(0, max);
    }

    private static String nullToEmpty(String v) {
        return v == null ? "" : v;
    }

    private static void entete(StringBuilder csv, String... colonnes) {
        for (int i = 0; i < colonnes.length; i++) {
            if (i > 0) {
                csv.append(SEP);
            }
            csv.append(colonnes[i]);
        }
        csv.append('\n');
    }

    private static void ligne(StringBuilder csv, String... valeurs) {
        for (int i = 0; i < valeurs.length; i++) {
            if (i > 0) {
                csv.append(SEP);
            }
            csv.append(echapper(valeurs[i]));
        }
        csv.append('\n');
    }

    private static String echapper(String valeur) {
        if (valeur == null) {
            return "";
        }
        if (valeur.indexOf(SEP) >= 0 || valeur.indexOf('"') >= 0 || valeur.indexOf('\n') >= 0) {
            return '"' + valeur.replace("\"", "\"\"") + '"';
        }
        return valeur;
    }
}
