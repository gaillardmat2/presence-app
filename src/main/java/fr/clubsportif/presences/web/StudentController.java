package fr.clubsportif.presences.web;

import fr.clubsportif.presences.domain.Monitor;
import fr.clubsportif.presences.domain.Student;
import fr.clubsportif.presences.security.AccessGuard;
import fr.clubsportif.presences.security.CurrentUser;
import fr.clubsportif.presences.service.AttendanceService;
import fr.clubsportif.presences.service.StudentService;
import fr.clubsportif.presences.web.form.StudentForm;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/**
 * Eleves vus par un moniteur : uniquement ceux de son propre groupe.
 * Hors administration, meme un administrateur reste limite a son groupe.
 */
@Controller
@RequestMapping("/eleves")
public class StudentController {

    private final StudentService studentService;
    private final AttendanceService attendanceService;
    private final CurrentUser currentUser;
    private final AccessGuard guard;

    public StudentController(StudentService studentService,
                             AttendanceService attendanceService,
                             CurrentUser currentUser,
                             AccessGuard guard) {
        this.studentService = studentService;
        this.attendanceService = attendanceService;
        this.currentUser = currentUser;
        this.guard = guard;
    }

    @GetMapping
    public String list(Model model) {
        Monitor monitor = requireGroupMonitor();
        model.addAttribute("group", monitor.getGroup());
        model.addAttribute("students", studentService.ofGroup(monitor.getGroup()));
        return "eleves/liste";
    }

    @GetMapping("/nouveau")
    public String createForm(Model model) {
        Monitor monitor = requireGroupMonitor();
        StudentForm form = new StudentForm();
        form.setGroupId(monitor.getGroup().getId());
        model.addAttribute("studentForm", form);
        model.addAttribute("group", monitor.getGroup());
        return "eleves/formulaire";
    }

    @PostMapping("/nouveau")
    public String create(@Valid @ModelAttribute("studentForm") StudentForm form,
                         BindingResult binding,
                         Model model,
                         RedirectAttributes redirect) {
        Monitor monitor = requireGroupMonitor();
        // Un moniteur ne peut creer un eleve que dans son propre groupe.
        form.setGroupId(monitor.getGroup().getId());
        if (binding.hasErrors()) {
            model.addAttribute("group", monitor.getGroup());
            return "eleves/formulaire";
        }
        Student student = studentService.create(form, monitor);
        redirect.addFlashAttribute("info", student.getFullName() + " a ete ajoute au groupe.");
        return "redirect:/eleves";
    }

    @GetMapping("/{id}")
    public String detail(@PathVariable Long id, Model model) {
        guard.requireStudentAccess(id);
        Student student = studentService.require(id);
        model.addAttribute("student", student);
        model.addAttribute("history", attendanceService.history(student, 12));
        return "eleves/fiche";
    }

    @GetMapping("/{id}/modifier")
    public String editForm(@PathVariable Long id, Model model) {
        guard.requireStudentAccess(id);
        Student student = studentService.require(id);
        guard.requireOwnGroup(student.getGroup().getId());
        model.addAttribute("studentForm", StudentForm.of(student));
        model.addAttribute("student", student);
        model.addAttribute("group", student.getGroup());
        return "eleves/formulaire";
    }

    @PostMapping("/{id}/modifier")
    public String edit(@PathVariable Long id,
                       @Valid @ModelAttribute("studentForm") StudentForm form,
                       BindingResult binding,
                       Model model,
                       RedirectAttributes redirect) {
        guard.requireStudentAccess(id);
        Student student = studentService.require(id);
        guard.requireOwnGroup(student.getGroup().getId());
        form.setGroupId(student.getGroup().getId());
        if (binding.hasErrors()) {
            model.addAttribute("student", student);
            model.addAttribute("group", student.getGroup());
            return "eleves/formulaire";
        }
        studentService.update(id, form);
        redirect.addFlashAttribute("info", "Fiche mise a jour.");
        return "redirect:/eleves/" + id;
    }

    @PostMapping("/{id}/desactiver")
    public String deactivate(@PathVariable Long id, RedirectAttributes redirect) {
        guard.requireStudentAccess(id);
        Student student = studentService.require(id);
        guard.requireOwnGroup(student.getGroup().getId());
        studentService.deactivate(id);
        redirect.addFlashAttribute("info", student.getFullName() + " ne fait plus partie du groupe.");
        return "redirect:/eleves";
    }

    private Monitor requireGroupMonitor() {
        Monitor monitor = currentUser.requireMonitor();
        if (monitor.getGroup() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Vous n'etes rattache a aucun groupe");
        }
        return monitor;
    }
}
