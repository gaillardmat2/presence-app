package fr.clubsportif.presences.web.admin;

import fr.clubsportif.presences.security.AccessGuard;
import fr.clubsportif.presences.service.ActivityLogService;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.ZoneId;

/**
 * Journal d'activite, reserve a l'administrateur systeme.
 *
 * <p>L'URL est sous {@code /admin/systeme}, deja limitee au role systeme par la
 * configuration de securite ; {@link AccessGuard#requireSysadmin()} le redit
 * ici, pour que la regle tienne meme si un jour l'URL change. Les gerants
 * ({@code CLUB_ADMIN}) et les moniteurs n'y ont pas acces.</p>
 */
@Controller
@RequestMapping("/admin/systeme")
public class AdminActivityLogController {

    private final ActivityLogService activityLogService;
    private final AccessGuard guard;

    public AdminActivityLogController(ActivityLogService activityLogService, AccessGuard guard) {
        this.activityLogService = activityLogService;
        this.guard = guard;
    }

    @GetMapping("/journal")
    public String page(Model model) {
        guard.requireSysadmin();
        model.addAttribute("logs", activityLogService.recent());
        model.addAttribute("limite", ActivityLogService.PAGE_SIZE);
        model.addAttribute("fuseau", ActivityLogService.ZONE.getId());
        return "admin/journal";
    }

    @GetMapping("/journal.csv")
    public ResponseEntity<byte[]> telecharger() {
        guard.requireSysadmin();
        String contenu = activityLogService.toCsv();
        String nom = "journal-activite-"
                + LocalDate.now(ZoneId.of("Europe/Brussels"))
                + ".csv";
        return ResponseEntity.ok()
                .contentType(new MediaType("text", "csv", StandardCharsets.UTF_8))
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + nom + "\"")
                .body(contenu.getBytes(StandardCharsets.UTF_8));
    }
}
