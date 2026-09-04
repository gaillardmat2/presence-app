package fr.clubsportif.presences.web;

import fr.clubsportif.presences.domain.Monitor;
import fr.clubsportif.presences.domain.Student;
import fr.clubsportif.presences.domain.TrainingGroup;
import fr.clubsportif.presences.repository.TrainingGroupRepository;
import fr.clubsportif.presences.security.AccessGuard;
import fr.clubsportif.presences.security.CurrentUser;
import fr.clubsportif.presences.service.AccountJournal;
import fr.clubsportif.presences.service.AttendanceService;
import fr.clubsportif.presences.service.StudentService;
import fr.clubsportif.presences.web.form.StudentForm;
import jakarta.validation.Valid;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.util.List;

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
    private final TrainingGroupRepository groupRepository;
    private final AccountJournal journal;

    public StudentController(StudentService studentService,
                             AttendanceService attendanceService,
                             CurrentUser currentUser,
                             AccessGuard guard,
                             TrainingGroupRepository groupRepository,
                             AccountJournal journal) {
        this.studentService = studentService;
        this.attendanceService = attendanceService;
        this.currentUser = currentUser;
        this.guard = guard;
        this.groupRepository = groupRepository;
        this.journal = journal;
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
        journal.recordOwn(monitor, "Vous avez inscrit " + student.getFullName() + " dans le groupe.");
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
        // Reserve au moniteur responsable : les autres inscrivent et retirent,
        // mais ne retouchent pas une fiche existante.
        guard.requireGroupResponsible(student.getGroup().getId());
        model.addAttribute("studentForm", StudentForm.of(student));
        model.addAttribute("student", student);
        model.addAttribute("group", student.getGroup());
        model.addAttribute("transferGroups", transferTargets(student));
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
        guard.requireGroupResponsible(student.getGroup().getId());

        // Le groupe d'accueil vient du formulaire ; sa legitimite est verifiee
        // par AccessGuard.requireGroupAssignment lors de l'enregistrement.
        if (form.getGroupId() == null) {
            form.setGroupId(student.getGroup().getId());
        }

        if (binding.hasErrors()) {
            model.addAttribute("student", student);
            model.addAttribute("group", student.getGroup());
            model.addAttribute("transferGroups", transferTargets(student));
            return "eleves/formulaire";
        }

        boolean moved = !form.getGroupId().equals(student.getGroup().getId());
        studentService.update(id, form);

        Monitor auteur = currentUser.requireMonitor();
        journal.recordOwn(auteur, moved
                ? "Vous avez transfere " + student.getFullName() + " vers un autre groupe."
                : "Vous avez modifie la fiche de " + student.getFullName() + ".");

        if (moved) {
            // Apres un transfert, l'eleve ne fait plus partie du groupe du
            // responsable : sa fiche ne lui est plus accessible.
            redirect.addFlashAttribute("info",
                    student.getFullName() + " a ete transfere dans un autre groupe.");
            return "redirect:/eleves";
        }
        redirect.addFlashAttribute("info", "Fiche mise a jour.");
        return "redirect:/eleves/" + id;
    }

    /** Groupes du club vers lesquels le responsable peut transferer un eleve. */
    private List<TrainingGroup> transferTargets(Student student) {
        TrainingGroup current = student.getGroup();
        if (current == null || current.getClub() == null) {
            return List.of();
        }
        return groupRepository.findByClubAndActiveTrueOrderByNameAsc(current.getClub());
    }

    @PostMapping("/{id}/desactiver")
    public String deactivate(@PathVariable Long id, RedirectAttributes redirect) {
        guard.requireStudentAccess(id);
        Student student = studentService.require(id);
        guard.requireOwnGroup(student.getGroup().getId());
        studentService.deactivate(id);
        journal.recordOwn(currentUser.requireMonitor(),
                "Vous avez retire " + student.getFullName() + " du groupe.");
        redirect.addFlashAttribute("info", student.getFullName() + " ne fait plus partie du groupe.");
        return "redirect:/eleves";
    }

    private Monitor requireGroupMonitor() {
        Monitor monitor = currentUser.requireMonitor();
        if (monitor.getGroup() == null) {
            throw new NoGroupAssignedException(
                    "Vous n'etes rattache a aucun groupe : il n'y a donc aucun eleve a afficher.");
        }
        return monitor;
    }
}
