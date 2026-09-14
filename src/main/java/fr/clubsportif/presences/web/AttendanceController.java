package fr.clubsportif.presences.web;

import fr.clubsportif.presences.domain.*;
import fr.clubsportif.presences.security.AccessGuard;
import fr.clubsportif.presences.security.CurrentUser;
import fr.clubsportif.presences.service.AccountJournal;
import fr.clubsportif.presences.service.AttendanceService;
import fr.clubsportif.presences.service.GroupActivityService;
import fr.clubsportif.presences.service.ClubService;
import fr.clubsportif.presences.service.ModuleService;
import fr.clubsportif.presences.service.MonitorService;
import fr.clubsportif.presences.service.SessionCalendar;
import fr.clubsportif.presences.service.WeekdayPassService;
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
    private final SessionCalendar calendar;
    private final AccountJournal journal;
    private final MonitorService monitorService;
    private final GroupActivityService activityService;
    private final WeekdayPassService passService;
    private final ModuleService modules;

    public AttendanceController(AttendanceService attendanceService,
                                ClubService clubService,
                                CurrentUser currentUser,
                                AccessGuard guard,
                                SessionCalendar calendar,
                                AccountJournal journal,
                                MonitorService monitorService,
                                GroupActivityService activityService,
                                WeekdayPassService passService,
                                ModuleService modules) {
        this.attendanceService = attendanceService;
        this.clubService = clubService;
        this.currentUser = currentUser;
        this.guard = guard;
        this.calendar = calendar;
        this.journal = journal;
        this.monitorService = monitorService;
        this.activityService = activityService;
        this.passService = passService;
        this.modules = modules;
    }

    /**
     * Sans date, on ouvre sur la <strong>prochaine seance du groupe</strong>,
     * aujourd'hui compris. Le repere etait « le dimanche de la semaine en
     * cours » ; parler de semaine n'a plus de sens quand un groupe s'entraine
     * le mardi et le samedi.
     */
    @GetMapping
    public String current(@RequestParam(value = "groupe", required = false) Long groupId) {
        TrainingGroup group = resolveGroup(groupId);
        LocalDate date = calendar.currentOrNext(group, LocalDate.now());
        if (date == null) {
            throw new NoTrainingDayException(
                    "Le groupe " + group.getName() + " n'a aucun jour d'entrainement : "
                            + "un administrateur doit en choisir au moins un sur la fiche du groupe.");
        }
        String suffix = groupId == null ? "" : "?groupe=" + groupId;
        return "redirect:/appel/" + date + suffix;
    }

    @GetMapping("/{date}")
    public String sheet(@PathVariable @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
                        @RequestParam(value = "groupe", required = false) Long groupId,
                        Model model) {

        TrainingGroup group = resolveGroup(groupId);
        // Un jour reserve aux ceintures noires ne s'ouvre qu'avec le grade ou un
        // laissez-passer pour CETTE date. L'exception levee ici n'est pas une
        // 403 : l'ecran qui la traite propose de demander l'autorisation.
        guard.requireSessionAccess(group, date);
        var sheet = attendanceService.sheet(group, date);

        // Reperes de navigation. Sans eux, une feuille consultee trois semaines
        // en arriere ressemble trait pour trait a celle du jour, et c'est ainsi
        // qu'on saisit un appel sur la mauvaise date.
        LocalDate aujourdhui = LocalDate.now();
        LocalDate prochaine = calendar.currentOrNext(group, aujourdhui);

        model.addAttribute("sheet", sheet);
        model.addAttribute("date", date);
        model.addAttribute("previousDate", calendar.previous(group, date));
        model.addAttribute("nextDate", calendar.next(group, date));
        model.addAttribute("nextSessionDate", prochaine);
        model.addAttribute("isNextSession", date.equals(prochaine));
        model.addAttribute("dayGap", ChronoUnit.DAYS.between(aujourdhui, date));
        model.addAttribute("isFuture", date.isAfter(aujourdhui));
        model.addAttribute("isToday", date.equals(aujourdhui));
        model.addAttribute("statuses", AttendanceStatus.values());
        model.addAttribute("empreinte", activityService.stamp(group.getId(), date));

        // Le selecteur des groupes encadres. Il pointe vers /appel et non vers
        // la date affichee : le mardi n'existe pas dans le calendrier du groupe
        // du dimanche, et proposer un lien qui refuserait de s'ouvrir serait
        // pire que pas de lien. /appel calcule la prochaine seance du groupe
        // choisi, ce qui est justement ce qu'on cherche en changeant de groupe.
        model.addAttribute("mesGroupes", currentUser.requireMonitor().getMesGroupes());
        model.addAttribute("groupeCourant", group.getId());
        model.addAttribute("selecteurAction", "/appel");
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
        guard.requireSessionAccess(group, date);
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
        guard.requireSessionAccess(group, date);
        TrainingSession session = attendanceService.getOrCreateSession(group, date);
        attendanceService.setStudentStatus(session, studentId, status, comment, currentUser.requireMonitor());
        return redirectToSheet(date, groupId);
    }

    @PostMapping("/{date}/moniteur/{monitorId}")
    public String setMonitor(@PathVariable @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
                             @PathVariable Long monitorId,
                             @RequestParam("statut") MonitorPresence status,
                             @RequestParam(value = "motif", required = false) String reason,
                             @RequestParam(value = "dureeHeures", required = false) String heures,
                             @RequestParam(value = "dureeMinutes", required = false) String minutes,
                             @RequestParam(value = "groupe", required = false) Long groupId,
                             RedirectAttributes redirect) {

        TrainingGroup group = resolveGroup(groupId);
        guard.requireSessionAccess(group, date);
        TrainingSession session = attendanceService.getOrCreateSession(group, date);
        Monitor auteur = currentUser.requireMonitor();
        attendanceService.setMonitorStatus(session, monitorId, status, reason,
                auteur, date.isAfter(LocalDate.now()));

        // Sans JavaScript, le temps voyage avec le bouton de statut : les champs
        // ne sont rendus qu'a ceux qui ont le droit de les remplir, et le
        // service revalide ce droit de toute facon.
        if (heures != null || minutes != null) {
            attendanceService.setMonitorMinutes(session, monitorId, enMinutes(heures, minutes), auteur);
        }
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
        guard.requireSessionAccess(group, date);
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
        guard.requireSessionAccess(group, date);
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
    /**
     * Enregistre la saisie <strong>sans valider</strong>.
     *
     * <h2>Pourquoi cet endpoint existe</h2>
     * Le script retient les statuts dans la page et ne les envoie qu'a la
     * validation. C'etait tenable tant que quitter la feuille voulait dire
     * quitter l'application ; la bascule vers la comptabilite a change cela —
     * un bouton d'en-tete, un clic, et une feuille a moitie remplie
     * disparaissait.
     *
     * <p>Enregistrer n'est pas valider, et la distinction est tout l'interet :
     * les presences partent en base, la seance reste <em>en cours</em>, aucun
     * controle d'absences repetees ne se declenche, et la feuille se reprend
     * plus tard sans qu'un administrateur ait a la rouvrir. Valider a la place
     * du moniteur aurait ete un acte metier commis par un bouton de
     * navigation.</p>
     *
     * <p>Le parametre {@code module} permet d'enchainer : on enregistre, puis
     * on bascule. Absent, on revient simplement sur la feuille.</p>
     */
    @PostMapping("/{date}/enregistrer")
    public String enregistrer(@PathVariable @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
                              @RequestParam(value = "groupe", required = false) Long groupId,
                              @RequestParam(value = "module", required = false) String module,
                              @RequestParam Map<String, String> saisies,
                              jakarta.servlet.http.HttpServletRequest request,
                              RedirectAttributes redirect) {

        TrainingGroup group = resolveGroup(groupId);
        guard.requireSessionAccess(group, date);
        TrainingSession session = attendanceService.getOrCreateSession(group, date);
        Monitor auteur = currentUser.requireMonitor();

        int lignes = attendanceService.applyBatch(session, saisies, auteur, date.isAfter(LocalDate.now()));

        redirect.addFlashAttribute("info", lignes == 0
                ? "Rien a enregistrer : la feuille du " + date + " est inchangee."
                : lignes + " saisie(s) enregistree(s) pour le " + date
                        + ". L'appel n'est pas valide : reprenez-le quand vous voulez.");

        String ailleurs = modules.basculerSiDemande(module, request);
        return ailleurs != null ? "redirect:" + ailleurs : redirectToSheet(date, groupId);
    }

    @PostMapping("/{date}/valider")
    public String validate(@PathVariable @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
                           @RequestParam(value = "groupe", required = false) Long groupId,
                           @RequestParam Map<String, String> saisies,
                           RedirectAttributes redirect) {

        TrainingGroup group = resolveGroup(groupId);
        guard.requireSessionAccess(group, date);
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

    /**
     * Les deux champs a l'ecran en une valeur : le serveur stocke des minutes,
     * la personne pense en heures et en minutes.
     *
     * <p>Deux champs vides valent <em>effacer</em>, et non zero — sans cela, on
     * ne pourrait jamais revenir sur une saisie erronee. Une valeur illisible
     * est traitee comme absente plutot que de faire echouer l'appel entier :
     * la presence, elle, a ete saisie.</p>
     */
    private Integer enMinutes(String heures, String minutes) {
        Integer h = entier(heures);
        Integer m = entier(minutes);
        if (h == null && m == null) {
            return null;
        }
        return (h == null ? 0 : h) * 60 + (m == null ? 0 : m);
    }

    private Integer entier(String valeur) {
        if (valeur == null || valeur.isBlank()) {
            return null;
        }
        try {
            return Integer.valueOf(valeur.trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /**
     * Seance fermee faute de laissez-passer. On explique, et on propose de
     * demander — une page d'erreur generique laisserait le moniteur devant une
     * porte close sans lui dire ou frapper.
     */
    @ExceptionHandler(AccessGuard.SessionNotAllowedException.class)
    public String sessionRefusee(AccessGuard.SessionNotAllowedException e, Model model) {
        Monitor moi = currentUser.requireMonitor();
        model.addAttribute("groupe", e.getGroup());
        model.addAttribute("date", e.getDate());
        model.addAttribute("club", e.getGroup().getClub());
        model.addAttribute("demande", passService.find(moi, e.getGroup(), e.getDate()));
        return "appel-refuse";
    }

    /** Demande d'un laissez-passer pour une seance precise. */
    @PostMapping("/{date}/laissez-passer")
    public String demanderLaissezPasser(
            @PathVariable @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @RequestParam(value = "groupe", required = false) Long groupId,
            @RequestParam(value = "motif", required = false) String motif,
            RedirectAttributes redirect) {

        TrainingGroup group = resolveGroup(groupId);
        passService.request(currentUser.requireMonitor(), group, date, motif);
        redirect.addFlashAttribute("info",
                "Demande envoyee. Un administrateur du club doit l'accorder ; "
                        + "vous serez prevenu sous la cloche.");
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
