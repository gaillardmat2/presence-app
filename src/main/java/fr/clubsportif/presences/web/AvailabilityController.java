package fr.clubsportif.presences.web;

import fr.clubsportif.presences.domain.Monitor;
import fr.clubsportif.presences.domain.MonitorAttendance;
import fr.clubsportif.presences.domain.MonitorPresence;
import fr.clubsportif.presences.domain.TrainingGroup;
import fr.clubsportif.presences.repository.TrainingGroupRepository;
import fr.clubsportif.presences.security.AccessGuard;
import fr.clubsportif.presences.repository.MonitorAttendanceRepository;
import fr.clubsportif.presences.security.CurrentUser;
import fr.clubsportif.presences.service.AccountJournal;
import fr.clubsportif.presences.service.AttendanceService;
import fr.clubsportif.presences.service.SessionCalendar;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Declaration de disponibilite du moniteur pour les prochains dimanches.
 * Une absence declaree previent immediatement le responsable du groupe.
 */
@Controller
@RequestMapping("/ma-presence")
public class AvailabilityController {

    /**
     * Nombre de seances proposees a la declaration. Compte en seances et non en
     * semaines : un groupe du mardi et du samedi en tient deux par semaine, et
     * huit semaines lui feraient seize lignes a remplir.
     */
    private static final int SESSIONS_AHEAD = 8;

    private final AttendanceService attendanceService;
    private final MonitorAttendanceRepository monitorAttendanceRepository;
    private final CurrentUser currentUser;
    private final SessionCalendar calendar;
    private final AccountJournal journal;
    private final AccessGuard guard;
    private final TrainingGroupRepository groupRepository;

    public AvailabilityController(AttendanceService attendanceService,
                                  MonitorAttendanceRepository monitorAttendanceRepository,
                                  CurrentUser currentUser,
                                  SessionCalendar calendar,
                                  AccountJournal journal,
                                  AccessGuard guard,
                                  TrainingGroupRepository groupRepository) {
        this.attendanceService = attendanceService;
        this.monitorAttendanceRepository = monitorAttendanceRepository;
        this.currentUser = currentUser;
        this.guard = guard;
        this.groupRepository = groupRepository;
        this.calendar = calendar;
        this.journal = journal;
    }

    @GetMapping
    public String list(@RequestParam(value = "groupe", required = false) Long groupId, Model model) {
        Monitor monitor = currentUser.requireMonitor();
        if (monitor.getGroup() == null) {
            throw new NoGroupAssignedException(
                    "Vous n'etes rattache a aucun groupe : vous ne pouvez pas encore declarer vos presences.");
        }
        TrainingGroup groupe = groupeChoisi(monitor, groupId);

        // Les prochaines seances du groupe, restreintes aux jours ou ce
        // moniteur encadre : lui proposer un dimanche alors qu'il ne vient que
        // le mardi reviendrait a lui demander une reponse qui n'existe pas.
        List<LocalDate> dates = calendar.upcomingSessions(
                groupe, joursDuMoniteur(monitor, groupe), LocalDate.now(), SESSIONS_AHEAD);

        Map<LocalDate, MonitorAttendance> byDate = new HashMap<>();
        if (!dates.isEmpty()) {
            for (MonitorAttendance record : monitorAttendanceRepository
                    .findByMonitorAndSession_DateBetweenOrderBySession_DateAsc(
                            monitor, dates.get(0), dates.get(dates.size() - 1))) {
                byDate.put(record.getSession().getDate(), record);
            }
        }

        List<Row> rows = new ArrayList<>();
        for (LocalDate date : dates) {
            MonitorAttendance record = byDate.get(date);
            rows.add(new Row(date,
                    record == null ? MonitorPresence.UNKNOWN : record.getStatus(),
                    record == null ? null : record.getReason()));
        }

        model.addAttribute("rows", rows);
        model.addAttribute("group", groupe);
        model.addAttribute("joursLabel",
                fr.clubsportif.presences.domain.TrainingDays.label(joursDuMoniteur(monitor, groupe)));
        model.addAttribute("mesGroupes", monitor.getMesGroupes());
        model.addAttribute("groupeCourant", groupe.getId());
        model.addAttribute("selecteurAction", "/ma-presence");
        return "ma-presence";
    }

    /**
     * Le groupe demande, ou le rattachement a defaut.
     *
     * <p>Declarer sa disponibilite n'a de sens que sur un groupe qu'on encadre :
     * la garde est celle qui vaut hors de l'administration, et elle connait
     * desormais les groupes encadres en plus.</p>
     */
    private TrainingGroup groupeChoisi(Monitor monitor, Long groupId) {
        if (groupId == null || groupId.equals(monitor.getGroup().getId())) {
            return monitor.getGroup();
        }
        guard.requireOwnGroup(groupId);
        return groupRepository.findById(groupId)
                .orElseThrow(() -> new org.springframework.web.server.ResponseStatusException(
                        org.springframework.http.HttpStatus.NOT_FOUND, "Groupe introuvable"));
    }

    /**
     * Les jours ou ce moniteur encadre dans son club actif. A defaut de
     * declaration, tous les jours du groupe : mieux vaut proposer trop que de
     * laisser un ecran vide a quelqu'un qui vient bel et bien.
     */
    private java.util.Set<java.time.DayOfWeek> joursDuMoniteur(Monitor monitor, TrainingGroup groupe) {
        var membership = monitor.activeMembership();
        var jours = membership == null ? java.util.Set.<java.time.DayOfWeek>of() : membership.getDays();
        return jours.isEmpty() ? groupe.getDays() : jours;
    }

    @PostMapping
    public String declare(@RequestParam("date") @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
                          @RequestParam("statut") MonitorPresence status,
                          @RequestParam(value = "motif", required = false) String reason,
                          @RequestParam(value = "groupe", required = false) Long groupId,
                          RedirectAttributes redirect) {
        Monitor monitor = currentUser.requireMonitor();
        // La declaration porte sur le groupe affiche. Elle partait toujours sur
        // le rattachement : depuis un ecran ouvert sur le mardi, se declarer
        // absent aurait ouvert la seance du dimanche et prevenu le mauvais
        // responsable.
        TrainingGroup groupe = groupeChoisi(monitor, groupId);
        attendanceService.declareOwnPresence(monitor, groupe, date, status, reason);
        journal.recordOwn(monitor, status == MonitorPresence.ABSENT
                ? "Vous vous etes declare absent pour le " + date + "."
                : "Vous avez confirme votre presence pour le " + date + ".");
        redirect.addFlashAttribute("info", status == MonitorPresence.ABSENT
                ? "Absence enregistree pour le " + date + ". Le responsable du groupe est prevenu."
                : "Presence confirmee pour le " + date + ".");
        return "redirect:/ma-presence?groupe=" + groupe.getId();
    }

    /** Une ligne du tableau de disponibilite. */
    public record Row(LocalDate date, MonitorPresence status, String reason) {

        public boolean isPresent() {
            return status == MonitorPresence.PRESENT;
        }

        public boolean isAbsent() {
            return status == MonitorPresence.ABSENT;
        }

        public boolean isUnknown() {
            return status == null || status == MonitorPresence.UNKNOWN;
        }
    }
}
