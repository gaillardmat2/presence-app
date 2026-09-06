package fr.clubsportif.presences.web;

import fr.clubsportif.presences.domain.*;
import fr.clubsportif.presences.security.AccessGuard;
import fr.clubsportif.presences.security.CurrentUser;
import fr.clubsportif.presences.service.AccountJournal;
import fr.clubsportif.presences.service.AttendanceService;
import fr.clubsportif.presences.service.GroupActivityService;
import fr.clubsportif.presences.service.ClubService;
import fr.clubsportif.presences.service.MonitorService;
import fr.clubsportif.presences.service.SundayCalendar;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.Map;

/**
 * Feuille d'appel. Un moniteur ne voit que son groupe ; un administrateur peut
 * ouvrir un autre groupe de son club en precisant le parametre "groupe".
 */
@Controller
@RequestMapping("/appel")
public class AttendanceController {

    private final AttendanceService attendanceService;
    private final ClubService clubService;
    private final CurrentUser currentUser;
    private final AccessGuard guard;
    private final SundayCalendar calendar;
    private final AccountJournal journal;
    private final MonitorService monitorService;
    private final GroupActivityService activityService;

    public AttendanceController(AttendanceService attendanceService,
                                ClubService clubService,
                                CurrentUser currentUser,
                                AccessGuard guard,
                                SundayCalendar calendar,
                                AccountJournal journal,
                                MonitorService monitorService,
                                GroupActivityService activityService) {
        this.attendanceService = attendanceService;
        this.clubService = clubService;
        this.currentUser = currentUser;
        this.guard = guard;
        this.calendar = calendar;
        this.journal = journal;
        this.monitorService = monitorService;
        this.activityService = activityService;
    }

    /**
     * Sans date, on ouvre sur le dimanche de la semaine en cours : c'est la
     * seance vers laquelle le club se dirige. Les semaines passees restent a un
     * clic, par les fleches de la feuille.
     */
    @GetMapping
    public String current(@RequestParam(value = "groupe", required = false) Long groupId) {
        LocalDate date = calendar.sundayOfWeek(LocalDate.now());
        String suffix = groupId == null ? "" : "?groupe=" + groupId;
        return "redirect:/appel/" + date + suffix;
    }

    @GetMapping("/{date}")
    public String sheet(@PathVariable @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
                        @RequestParam(value = "groupe", required = false) Long groupId,
                        Model model) {

        TrainingGroup group = resolveGroup(groupId);
        var sheet = attendanceService.sheet(group, date);

        // Reperes de navigation. Sans eux, une feuille consultee trois semaines
        // en arriere ressemble trait pour trait a celle du jour, et c'est ainsi
        // qu'on saisit un appel sur la mauvaise date.
        LocalDate thisWeek = calendar.sundayOfWeek(LocalDate.now());

        model.addAttribute("sheet", sheet);
        model.addAttribute("date", date);
        model.addAttribute("previousDate", calendar.previousSunday(date));
        model.addAttribute("nextDate", calendar.nextSunday(date));
        model.addAttribute("thisWeekDate", thisWeek);
        model.addAttribute("isThisWeek", date.equals(thisWeek));
        model.addAttribute("weekGap", ChronoUnit.WEEKS.between(thisWeek, date));
        model.addAttribute("isFuture", date.isAfter(LocalDate.now()));
        model.addAttribute("statuses", AttendanceStatus.values());
        model.addAttribute("empreinte", activityService.stamp(group.getId(), date));
        return "appel";
    }

    /**
     * Empreinte de l'activite du groupe sur cette seance. Interrogee par la page
     * toutes les vingt secondes : si elle differe de celle recue a l'ouverture,
     * un autre moniteur a touche la feuille, et un bandeau propose de recharger.
     */
    @GetMapping("/{date}/activite")
    @ResponseBody
    public Map<String, String> activity(@PathVariable @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
                                        @RequestParam(value = "groupe", required = false) Long groupId) {
        TrainingGroup group = resolveGroup(groupId);
        return Map.of("empreinte", activityService.stamp(group.getId(), date));
    }

    @PostMapping("/{date}/eleve/{studentId}")
    public String setStudent(@PathVariable @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
                             @PathVariable Long studentId,
                             @RequestParam("statut") AttendanceStatus status,
                             @RequestParam(value = "commentaire", required = false) String comment,
                             @RequestParam(value = "groupe", required = false) Long groupId,
                             RedirectAttributes redirect) {

        TrainingGroup group = resolveGroup(groupId);
        TrainingSession session = attendanceService.getOrCreateSession(group, date);
        attendanceService.setStudentStatus(session, studentId, status, comment, currentUser.requireMonitor());
        return redirectToSheet(date, groupId);
    }

    @PostMapping("/{date}/moniteur/{monitorId}")
    public String setMonitor(@PathVariable @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
                             @PathVariable Long monitorId,
                             @RequestParam("statut") MonitorPresence status,
                             @RequestParam(value = "motif", required = false) String reason,
                             @RequestParam(value = "groupe", required = false) Long groupId,
                             RedirectAttributes redirect) {

        TrainingGroup group = resolveGroup(groupId);
        TrainingSession session = attendanceService.getOrCreateSession(group, date);
        attendanceService.setMonitorStatus(session, monitorId, status, reason,
                currentUser.requireMonitor(), date.isAfter(LocalDate.now()));
        return redirectToSheet(date, groupId);
    }

    /**
     * Encodage du temps preste, hors saisie groupee. Ce chemin sert quand la
     * seance est deja validee : le temps se connait souvent apres coup, et
     * exiger une reouverture pour l'inscrire ferait revalider tout un appel
     * pour une ligne d'information. Pendant la saisie, le temps voyage avec le
     * reste de la feuille.
     */
    @PostMapping("/{date}/moniteur/{monitorId}/duree")
    public String setMonitorDuration(@PathVariable @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
                                     @PathVariable Long monitorId,
                                     @RequestParam(value = "duree", required = false) String duree,
                                     @RequestParam(value = "groupe", required = false) Long groupId,
                                     RedirectAttributes redirect) {

        TrainingGroup group = resolveGroup(groupId);
        TrainingSession session = attendanceService.getOrCreateSession(group, date);
        Integer minutes = (duree == null || duree.isBlank()) ? null : Integer.valueOf(duree.trim());

        attendanceService.setMonitorMinutes(session, monitorId, minutes, currentUser.requireMonitor());
        redirect.addFlashAttribute("info", minutes == null
                ? "Temps preste efface."
                : "Temps preste enregistre.");
        return redirectToSheet(date, groupId);
    }

    /**
     * Correction d'une ligne sur un appel deja valide, sans le rouvrir. La
     * seance reste validee ; seul un administrateur systeme y a droit.
     */
    @PostMapping("/{date}/eleve/{studentId}/corriger")
    public String correctStudent(@PathVariable @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
                                 @PathVariable Long studentId,
                                 @RequestParam("statut") AttendanceStatus status,
                                 @RequestParam(value = "commentaire", required = false) String comment,
                                 @RequestParam(value = "groupe", required = false) Long groupId,
                                 RedirectAttributes redirect) {

        TrainingGroup group = resolveGroup(groupId);
        TrainingSession session = attendanceService.getOrCreateSession(group, date);
        Monitor auteur = currentUser.requireMonitor();
        attendanceService.correctStudentStatus(session, studentId, status, comment, auteur);
        journal.recordOwn(auteur, "Vous avez corrige une presence sur l'appel valide du " + date + ".");
        redirect.addFlashAttribute("info", "Correction enregistree. L'appel reste valide.");
        return redirectToSheet(date, groupId);
    }

    /**
     * Reouverture : la saisie repart, et les moniteurs du groupe en sont avertis
     * sur leur profil. Les prevenir est le point : un appel rouvert sans que
     * personne ne le sache ne serait jamais repris.
     */
    @PostMapping("/{date}/rouvrir")
    public String reopen(@PathVariable @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
                         @RequestParam(value = "groupe", required = false) Long groupId,
                         RedirectAttributes redirect) {

        TrainingGroup group = resolveGroup(groupId);
        TrainingSession session = attendanceService.getOrCreateSession(group, date);
        Monitor auteur = currentUser.requireMonitor();
        attendanceService.reopen(session);

        journal.recordOwn(auteur,
                "Vous avez rouvert l'appel du " + date + " pour le groupe " + group.getName() + ".");
        for (Monitor moniteur : monitorService.ofGroup(group)) {
            if (!moniteur.getId().equals(auteur.getId())) {
                journal.recordAdmin(moniteur, "L'appel du " + date + " a ete rouvert : "
                        + "vous pouvez reprendre les presences du groupe " + group.getName() + ".");
            }
        }

        redirect.addFlashAttribute("info",
                "Appel rouvert. Les moniteurs du groupe en sont avertis.");
        return redirectToSheet(date, groupId);
    }

    /**
     * Validation. Quand le script tient la feuille, les statuts arrivent ici,
     * en un seul envoi : ils sont ecrits <em>avant</em> de figer la seance, car
     * une seance validee n'accepte plus de saisie. Sans script, ils ont deja ete
     * enregistres un par un et la carte de saisies arrive vide — le meme code
     * couvre les deux cas.
     */
    @PostMapping("/{date}/valider")
    public String validate(@PathVariable @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
                           @RequestParam(value = "groupe", required = false) Long groupId,
                           @RequestParam Map<String, String> saisies,
                           RedirectAttributes redirect) {

        TrainingGroup group = resolveGroup(groupId);
        TrainingSession session = attendanceService.getOrCreateSession(group, date);
        Monitor auteur = currentUser.requireMonitor();

        int lignes = attendanceService.applyBatch(session, saisies, auteur, date.isAfter(LocalDate.now()));
        attendanceService.validate(session, auteur);

        journal.recordOwn(auteur, "Vous avez valide l'appel du " + date + " pour le groupe " + group.getName() + ".");
        redirect.addFlashAttribute("info", lignes == 0
                ? "Appel valide pour le " + date + "."
                : "Appel valide pour le " + date + " : " + lignes + " presences enregistrees.");
        return redirectToSheet(date, groupId);
    }

    private String redirectToSheet(LocalDate date, Long groupId) {
        return "redirect:/appel/" + date + (groupId == null ? "" : "?groupe=" + groupId);
    }

    /**
     * Sans parametre, c'est le groupe du moniteur connecte. Avec parametre,
     * seul un administrateur du club peut ouvrir un autre groupe.
     */
    private TrainingGroup resolveGroup(Long groupId) {
        if (groupId == null) {
            Monitor monitor = currentUser.requireMonitor();
            if (monitor.getGroup() == null) {
                throw new NoGroupAssignedException(
                        "Vous n'etes rattache a aucun groupe : l'appel n'a pas encore de sens pour vous.");
            }
            return monitor.getGroup();
        }
        guard.requireGroupAccess(groupId);
        return clubService.requireGroup(groupId);
    }
}
