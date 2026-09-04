package fr.clubsportif.presences.web;

import fr.clubsportif.presences.domain.Monitor;
import fr.clubsportif.presences.domain.MonitorAttendance;
import fr.clubsportif.presences.domain.MonitorPresence;
import fr.clubsportif.presences.repository.MonitorAttendanceRepository;
import fr.clubsportif.presences.security.CurrentUser;
import fr.clubsportif.presences.service.AccountJournal;
import fr.clubsportif.presences.service.AttendanceService;
import fr.clubsportif.presences.service.SundayCalendar;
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

    private static final int WEEKS_AHEAD = 8;

    private final AttendanceService attendanceService;
    private final MonitorAttendanceRepository monitorAttendanceRepository;
    private final CurrentUser currentUser;
    private final SundayCalendar calendar;
    private final AccountJournal journal;

    public AvailabilityController(AttendanceService attendanceService,
                                  MonitorAttendanceRepository monitorAttendanceRepository,
                                  CurrentUser currentUser,
                                  SundayCalendar calendar,
                                  AccountJournal journal) {
        this.attendanceService = attendanceService;
        this.monitorAttendanceRepository = monitorAttendanceRepository;
        this.currentUser = currentUser;
        this.calendar = calendar;
        this.journal = journal;
    }

    @GetMapping
    public String list(Model model) {
        Monitor monitor = currentUser.requireMonitor();
        if (monitor.getGroup() == null) {
            throw new NoGroupAssignedException(
                    "Vous n'etes rattache a aucun groupe : vous ne pouvez pas encore declarer vos presences.");
        }

        List<LocalDate> dates = calendar.upcomingSundays(LocalDate.now(), WEEKS_AHEAD);
        Map<LocalDate, MonitorAttendance> byDate = new HashMap<>();
        for (MonitorAttendance record : monitorAttendanceRepository
                .findByMonitorAndSession_DateBetweenOrderBySession_DateAsc(
                        monitor, dates.get(0), dates.get(dates.size() - 1))) {
            byDate.put(record.getSession().getDate(), record);
        }

        List<Row> rows = new ArrayList<>();
        for (LocalDate date : dates) {
            MonitorAttendance record = byDate.get(date);
            rows.add(new Row(date,
                    record == null ? MonitorPresence.UNKNOWN : record.getStatus(),
                    record == null ? null : record.getReason()));
        }

        model.addAttribute("rows", rows);
        model.addAttribute("group", monitor.getGroup());
        return "ma-presence";
    }

    @PostMapping
    public String declare(@RequestParam("date") @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
                          @RequestParam("statut") MonitorPresence status,
                          @RequestParam(value = "motif", required = false) String reason,
                          RedirectAttributes redirect) {
        Monitor monitor = currentUser.requireMonitor();
        attendanceService.declareOwnPresence(monitor, date, status, reason);
        journal.recordOwn(monitor, status == MonitorPresence.ABSENT
                ? "Vous vous etes declare absent pour le " + date + "."
                : "Vous avez confirme votre presence pour le " + date + ".");
        redirect.addFlashAttribute("info", status == MonitorPresence.ABSENT
                ? "Absence enregistree pour le " + date + ". Le responsable du groupe est prevenu."
                : "Presence confirmee pour le " + date + ".");
        return "redirect:/ma-presence";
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
