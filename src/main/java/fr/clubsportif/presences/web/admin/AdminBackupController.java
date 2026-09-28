package fr.clubsportif.presences.web.admin;

import fr.clubsportif.presences.domain.Backup;
import fr.clubsportif.presences.security.AccessGuard;
import fr.clubsportif.presences.security.CurrentUser;
import fr.clubsportif.presences.domain.Monitor;
import fr.clubsportif.presences.service.AccountJournal;
import fr.clubsportif.presences.service.AttendanceExportService;
import fr.clubsportif.presences.service.BackupService;
import fr.clubsportif.presences.service.DeletionService;
import fr.clubsportif.presences.service.RestoreService;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;

/**
 * Export et sauvegardes, reserves a l'administrateur systeme.
 *
 * L'URL est sous {@code /admin/systeme}, deja limitee au role systeme par la
 * configuration de securite ; {@link AccessGuard#requireSysadmin()} le redit ici,
 * pour que la regle tienne meme si un jour l'URL change.
 */
@Controller
@RequestMapping("/admin/systeme")
public class AdminBackupController {

    private final BackupService backupService;
    private final RestoreService restoreService;
    private final DeletionService deletionService;
    private final AttendanceExportService exportService;
    private final AccessGuard guard;
    private final CurrentUser currentUser;
    private final AccountJournal journal;

    public AdminBackupController(BackupService backupService,
                                 RestoreService restoreService,
                                 DeletionService deletionService,
                                 AttendanceExportService exportService,
                                 AccessGuard guard,
                                 CurrentUser currentUser,
                                 AccountJournal journal) {
        this.backupService = backupService;
        this.restoreService = restoreService;
        this.deletionService = deletionService;
        this.exportService = exportService;
        this.guard = guard;
        this.currentUser = currentUser;
        this.journal = journal;
    }

    @GetMapping("/sauvegardes")
    public String page(Model model) {
        guard.requireSysadmin();
        model.addAttribute("backups", backupService.list());
        model.addAttribute("annee", LocalDate.now().getYear());
        return "admin/sauvegardes";
    }

    // ----------------------------------------------------------- export CSV

    @GetMapping("/export/eleves.csv")
    public ResponseEntity<byte[]> exportStudents(
            @RequestParam(value = "annee", required = false) Integer annee) {
        guard.requireSysadmin();
        int an = annee == null ? LocalDate.now().getYear() : annee;
        return csv("presences-eleves-" + an + ".csv", exportService.students(an));
    }

    @GetMapping("/export/moniteurs.csv")
    public ResponseEntity<byte[]> exportMonitors(
            @RequestParam(value = "annee", required = false) Integer annee) {
        guard.requireSysadmin();
        int an = annee == null ? LocalDate.now().getYear() : annee;
        return csv("presences-moniteurs-" + an + ".csv", exportService.monitors(an));
    }

    // ------------------------------------------------------------ sauvegardes

    @PostMapping("/sauvegardes")
    public String create(RedirectAttributes redirect) {
        guard.requireSysadmin();
        Backup backup = backupService.create(Backup.Origin.MANUAL,
                currentUser.requireMonitor().getFullName());
        redirect.addFlashAttribute("info",
                "Sauvegarde prise : " + backup.getRowCount() + " lignes.");
        return "redirect:/admin/systeme/sauvegardes";
    }

    /** Telechargement du contenu, en JSON lisible. */
    @GetMapping("/sauvegardes/{id}.json")
    public ResponseEntity<byte[]> download(@PathVariable Long id) {
        guard.requireSysadmin();
        Backup backup = backupService.require(id);
        byte[] corps = backupService.json(backup).getBytes(StandardCharsets.UTF_8);
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_JSON)
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        "attachment; filename=\"sauvegarde-" + id + ".json\"")
                .body(corps);
    }

    /**
     * Remet dans la base une sauvegarde telechargee.
     *
     * <p>C'est le chemin du retour apres la fermeture d'un club : le fichier
     * redevient une sauvegarde ordinaire, puis se restaure par l'apercu. Il
     * n'est pas restaure ici — televerser n'est pas decider.</p>
     */
    @PostMapping("/sauvegardes/importer")
    public String importer(@RequestParam("fichier") org.springframework.web.multipart.MultipartFile fichier,
                           RedirectAttributes redirect) {
        guard.requireSysadmin();
        if (fichier == null || fichier.isEmpty()) {
            redirect.addFlashAttribute("error", "Aucun fichier n'a ete choisi.");
            return "redirect:/admin/systeme/sauvegardes";
        }
        try {
            String json = new String(fichier.getBytes(), StandardCharsets.UTF_8);
            Backup importee = backupService.importer(json,
                    currentUser.requireMonitor().getFullName());
            redirect.addFlashAttribute("info", "Sauvegarde importee : " + importee.getRowCount()
                    + " lignes. Ouvrez « Restaurer » pour voir ce qu'elle remettrait en place.");
            return "redirect:/admin/systeme/sauvegardes/" + importee.getId() + "/restaurer";
        } catch (IllegalArgumentException e) {
            redirect.addFlashAttribute("error", e.getMessage());
        } catch (java.io.IOException e) {
            redirect.addFlashAttribute("error", "Fichier illisible.");
        }
        return "redirect:/admin/systeme/sauvegardes";
    }

    // ----------------------------------------------------------- restauration

    /**
     * Apercu avant restauration. L'ecran est obligatoire : personne ne devrait
     * lancer une remise en place sans avoir vu, table par table, ce qu'elle va
     * ajouter et ce qu'elle va laisser en place.
     */
    @GetMapping("/sauvegardes/{id}/restaurer")
    public String restorePreview(@PathVariable Long id, Model model) {
        guard.requireSysadmin();
        Backup backup = backupService.require(id);
        model.addAttribute("backup", backup);
        model.addAttribute("plan", restoreService.preview(backup));
        return "admin/restauration";
    }

    @PostMapping("/sauvegardes/{id}/restaurer")
    public String restore(@PathVariable Long id, RedirectAttributes redirect) {
        guard.requireSysadmin();
        Backup backup = backupService.require(id);
        Monitor auteur = currentUser.requireMonitor();

        try {
            RestoreService.RestoreResult resultat = restoreService.apply(backup);
            if (resultat.isVide()) {
                redirect.addFlashAttribute("info",
                        "Rien a restaurer : toutes les lignes de cette sauvegarde sont deja en base.");
            } else {
                redirect.addFlashAttribute("info",
                        "Restauration effectuee : " + resultat.lignesInserees()
                                + " lignes reinserees (" + resultat.resume() + ").");
                journal.recordOwn(auteur, "Vous avez restaure la sauvegarde du "
                        + backup.getCreatedAt() + " : " + resultat.lignesInserees() + " lignes reinserees.");
            }
        } catch (RuntimeException e) {
            // La transaction a tout annule ; le seul degat possible est la
            // deception, et elle merite une phrase claire.
            redirect.addFlashAttribute("error",
                    "Restauration abandonnee, rien n'a ete modifie. " + e.getMessage());
            return "redirect:/admin/systeme/sauvegardes/" + id + "/restaurer";
        }
        return "redirect:/admin/systeme/sauvegardes";
    }

    // ------------------------------------------------------------ effacement

    /** Le mot a recopier pour confirmer. Court, sans accent, sans ambiguite. */
    private static final String MOT_DE_CONFIRMATION = "EFFACER";

    /**
     * Choix de la periode et decompte de ce qu'elle emporte. Tant qu'aucune
     * periode n'est choisie, la page ne montre que le formulaire.
     */
    @GetMapping("/effacement")
    public String deletionPage(@RequestParam(value = "periode", required = false) DeletionService.Period periode,
                               @RequestParam(value = "reference", required = false)
                               @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate reference,
                               Model model) {
        guard.requireSysadmin();
        model.addAttribute("periodes", DeletionService.Period.values());
        model.addAttribute("periode", periode);
        model.addAttribute("reference", reference == null ? LocalDate.now() : reference);
        model.addAttribute("motDeConfirmation", MOT_DE_CONFIRMATION);

        if (periode != null) {
            DeletionService.Scope scope = deletionService.scope(periode, reference);
            model.addAttribute("apercu", deletionService.preview(scope));
        }
        return "admin/effacement";
    }

    @PostMapping("/effacement")
    public String delete(@RequestParam("periode") DeletionService.Period periode,
                         @RequestParam(value = "reference", required = false)
                         @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate reference,
                         @RequestParam(value = "confirmation", required = false) String confirmation,
                         RedirectAttributes redirect) {
        guard.requireSysadmin();

        String retour = "redirect:/admin/systeme/effacement?periode=" + periode
                + (reference == null ? "" : "&reference=" + reference);

        if (!MOT_DE_CONFIRMATION.equalsIgnoreCase(confirmation == null ? "" : confirmation.trim())) {
            redirect.addFlashAttribute("error",
                    "Effacement annule : le mot de confirmation ne correspond pas.");
            return retour;
        }

        DeletionService.Scope scope = deletionService.scope(periode, reference);
        Monitor auteur = currentUser.requireMonitor();
        DeletionService.DeletionResult resultat = deletionService.delete(scope, auteur.getFullName());

        if (resultat.total() == 0) {
            redirect.addFlashAttribute("info",
                    "Rien a effacer sur " + scope.label() + " : aucune seance enregistree.");
            return retour;
        }

        redirect.addFlashAttribute("info",
                "Efface sur " + scope.label() + " : " + resultat.seances() + " seances, "
                        + resultat.presencesEleves() + " presences d'eleves, "
                        + resultat.presencesMoniteurs() + " de moniteurs, "
                        + resultat.alertes() + " alertes non traitees. "
                        + "Une sauvegarde a ete prise juste avant : elle est en tete de liste.");
        journal.recordOwn(auteur, "Vous avez efface les presences de " + scope.label()
                + " (" + resultat.total() + " lignes). Sauvegarde prealable n° " + resultat.backupId() + ".");

        return "redirect:/admin/systeme/sauvegardes";
    }

    // -------------------------------------------------------- remise a zero

    /** Plus long que « EFFACER », a la mesure de ce qu'il declenche. */
    private static final String MOT_DE_REINITIALISATION = "REINITIALISER";

    @GetMapping("/reinitialisation")
    public String resetPage(Model model) {
        guard.requireSysadmin();
        model.addAttribute("apercu", deletionService.resetPreview());
        model.addAttribute("motDeConfirmation", MOT_DE_REINITIALISATION);
        return "admin/reinitialisation";
    }

    @PostMapping("/reinitialisation")
    public String reset(@RequestParam(value = "confirmation", required = false) String confirmation,
                        RedirectAttributes redirect) {
        guard.requireSysadmin();

        if (!MOT_DE_REINITIALISATION.equalsIgnoreCase(confirmation == null ? "" : confirmation.trim())) {
            redirect.addFlashAttribute("error",
                    "Remise a zero annulee : le mot de confirmation ne correspond pas.");
            return "redirect:/admin/systeme/reinitialisation";
        }

        Monitor auteur = currentUser.requireMonitor();
        String nom = auteur.getFullName();

        try {
            DeletionService.ResetResult resultat = deletionService.reset(nom);
            // Le journal de l'auteur vient d'etre efface avec le reste : cette
            // ligne est donc la premiere de la base remise a zero, et elle dit
            // ou retrouver ce qui a ete emporte.
            journal.recordAdmin(auteur, "Base remise a zero : " + resultat.lignes()
                    + " lignes supprimees. Sauvegarde prealable n° " + resultat.backupId()
                    + ", restaurable depuis l'ecran Sauvegardes.");
            redirect.addFlashAttribute("info",
                    "Base remise a zero : " + resultat.lignes() + " lignes supprimees, "
                            + resultat.sysadmins() + " comptes systeme conserves. "
                            + "Une sauvegarde a ete prise juste avant : elle est en tete de liste.");
        } catch (RuntimeException e) {
            redirect.addFlashAttribute("error",
                    "Remise a zero abandonnee, rien n'a ete modifie. " + e.getMessage());
            return "redirect:/admin/systeme/reinitialisation";
        }
        return "redirect:/admin/systeme/sauvegardes";
    }

    private ResponseEntity<byte[]> csv(String nom, String contenu) {
        return ResponseEntity.ok()
                .contentType(new MediaType("text", "csv", StandardCharsets.UTF_8))
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + nom + "\"")
                .body(contenu.getBytes(StandardCharsets.UTF_8));
    }
}
