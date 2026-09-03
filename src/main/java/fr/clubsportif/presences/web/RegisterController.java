package fr.clubsportif.presences.web;

import fr.clubsportif.presences.domain.Monitor;
import fr.clubsportif.presences.domain.TrainingGroup;
import fr.clubsportif.presences.security.AccessGuard;
import fr.clubsportif.presences.security.CurrentUser;
import fr.clubsportif.presences.service.AttendanceService;
import fr.clubsportif.presences.service.ClubService;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

/** Registre des presences du groupe : une ligne par eleve, une colonne par dimanche. */
@Controller
@RequestMapping("/registre")
public class RegisterController {

    private final AttendanceService attendanceService;
    private final ClubService clubService;
    private final CurrentUser currentUser;
    private final AccessGuard guard;

    public RegisterController(AttendanceService attendanceService,
                              ClubService clubService,
                              CurrentUser currentUser,
                              AccessGuard guard) {
        this.attendanceService = attendanceService;
        this.clubService = clubService;
        this.currentUser = currentUser;
        this.guard = guard;
    }

    @GetMapping
    public String register(@RequestParam(value = "groupe", required = false) Long groupId,
                           @RequestParam(value = "semaines", defaultValue = "10") int weeks,
                           Model model) {

        int bounded = Math.min(Math.max(weeks, 4), 26);
        TrainingGroup group;
        if (groupId == null) {
            Monitor monitor = currentUser.requireMonitor();
            if (monitor.getGroup() == null) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Vous n'etes rattache a aucun groupe");
            }
            group = monitor.getGroup();
        } else {
            guard.requireGroupAccess(groupId);
            group = clubService.requireGroup(groupId);
        }

        model.addAttribute("group", group);
        model.addAttribute("dates", attendanceService.registerDates(bounded));
        model.addAttribute("rows", attendanceService.groupRegister(group, bounded));
        model.addAttribute("weeks", bounded);
        return "registre";
    }
}
