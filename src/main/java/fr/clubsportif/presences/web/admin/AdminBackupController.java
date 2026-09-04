package fr.clubsportif.presences.web.admin;

import fr.clubsportif.presences.domain.Backup;
import fr.clubsportif.presences.security.AccessGuard;
import fr.clubsportif.presences.security.CurrentUser;
import fr.clubsportif.presences.domain.Monitor;
import fr.clubsportif.presences.service.AccountJournal;
import fr.clubsportif.presences.service.AttendanceExportService;
import fr.clubsportif.presences.service.BackupService;
import fr.clubsportif.presences.service.RestoreService;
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
    private final AttendanceExportService exportService;
    private final AccessGuard guard;
    private final CurrentUser currentUser;
    private final AccountJournal journal;

    public AdminBackupController(BackupService backupService,
                                 RestoreService restoreService,
                                 AttendanceExportService exportService,
                                 AccessGuard guard,
                                 CurrentUser currentUser,
                                 AccountJournal journal) {
        this.backupService = backupService;
        this.restoreService = restoreService;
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

    private ResponseEntity<byte[]> csv(String nom, String contenu) {
        return ResponseEntity.ok()
                .contentType(new MediaType("text", "csv", StandardCharsets.UTF_8))
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + nom + "\"")
                .body(contenu.getBytes(StandardCharsets.UTF_8));
    }
}
