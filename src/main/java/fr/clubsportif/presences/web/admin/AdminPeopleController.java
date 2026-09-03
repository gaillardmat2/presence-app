package fr.clubsportif.presences.web.admin;

import fr.clubsportif.presences.domain.Club;
import fr.clubsportif.presences.domain.Role;
import fr.clubsportif.presences.domain.Student;
import fr.clubsportif.presences.repository.StudentRepository;
import fr.clubsportif.presences.security.CurrentUser;
import fr.clubsportif.presences.service.ClubService;
import fr.clubsportif.presences.service.MonitorService;
import fr.clubsportif.presences.service.StudentService;
import fr.clubsportif.presences.web.form.MonitorForm;
import fr.clubsportif.presences.web.form.StudentForm;
import jakarta.validation.Valid;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/** Administration des personnes : moniteurs et eleves, sur tout le club. */
@Controller
@RequestMapping("/admin")
public class AdminPeopleController {

    private final MonitorService monitorService;
    private final StudentService studentService;
    private final ClubService clubService;
    private final StudentRepository studentRepository;
    private final AdminSupport support;
    private final CurrentUser currentUser;

    public AdminPeopleController(MonitorService monitorService,
                                 StudentService studentService,
                                 ClubService clubService,
                                 StudentRepository studentRepository,
                                 AdminSupport support,
                                 CurrentUser currentUser) {
        this.monitorService = monitorService;
        this.studentService = studentService;
        this.clubService = clubService;
        this.studentRepository = studentRepository;
        this.support = support;
        this.currentUser = currentUser;
    }

    // ------------------------------------------------------------ moniteurs

    @GetMapping("/moniteurs")
    public String monitors(@RequestParam(value = "club", required = false) Long clubId, Model model) {
        Club club = support.prepare(model, clubId);
        model.addAttribute("monitors", monitorService.ofClub(club));
        return "admin/moniteurs";
    }

    @GetMapping("/moniteurs/nouveau")
    public String newMonitor(@RequestParam(value = "club", required = false) Long clubId, Model model) {
        Club club = support.prepare(model, clubId);
        MonitorForm form = new MonitorForm();
        form.setClubId(club.getId());
        model.addAttribute("monitorForm", form);
        model.addAttribute("groups", clubService.groupsOf(club));
        model.addAttribute("roles", availableRoles());
        return "admin/moniteur-formulaire";
    }

    @GetMapping("/moniteurs/{id}")
    public String editMonitor(@PathVariable Long id, Model model) {
        var monitor = monitorService.require(id);
        Club club = support.prepare(model, monitor.getClub().getId());
        model.addAttribute("monitorForm", MonitorForm.of(monitor));
        model.addAttribute("monitor", monitor);
        model.addAttribute("groups", clubService.groupsOf(club));
        model.addAttribute("roles", availableRoles());
        return "admin/moniteur-formulaire";
    }

    @PostMapping("/moniteurs")
    public String saveMonitor(@Valid @ModelAttribute("monitorForm") MonitorForm form,
                              BindingResult binding,
                              Model model,
                              RedirectAttributes redirect) {
        if (binding.hasErrors()) {
            Club club = support.prepare(model, form.getClubId());
            model.addAttribute("groups", clubService.groupsOf(club));
            model.addAttribute("roles", availableRoles());
            return "admin/moniteur-formulaire";
        }
        if (form.getId() == null) {
            var created = monitorService.create(form, currentUser.requireMonitor());
            redirect.addFlashAttribute("info", form.isSendInvitation()
                    ? "Moniteur cree. Un lien d'inscription a ete envoye a " + created.getEmail() + "."
                    : "Moniteur cree. Pensez a lui envoyer son lien d'inscription.");
        } else {
            monitorService.update(form.getId(), form);
            redirect.addFlashAttribute("info", "Moniteur mis a jour.");
        }
        return "redirect:/admin/moniteurs" + support.clubParam(clubService.requireClub(form.getClubId()));
    }

    @PostMapping("/moniteurs/{id}/invitation")
    public String resendInvitation(@PathVariable Long id, RedirectAttributes redirect) {
        monitorService.resendInvitation(id, currentUser.requireMonitor());
        redirect.addFlashAttribute("info", "Lien d'inscription renvoye.");
        return "redirect:/admin/moniteurs";
    }

    @PostMapping("/moniteurs/{id}/actif")
    public String toggleMonitor(@PathVariable Long id,
                                @RequestParam("actif") boolean enabled,
                                RedirectAttributes redirect) {
        monitorService.setEnabled(id, enabled);
        redirect.addFlashAttribute("info", enabled ? "Compte reactive." : "Compte desactive.");
        return "redirect:/admin/moniteurs";
    }

    @PostMapping("/moniteurs/{id}/supprimer")
    public String deleteMonitor(@PathVariable Long id, RedirectAttributes redirect) {
        monitorService.delete(id);
        redirect.addFlashAttribute("info", "Moniteur supprime.");
        return "redirect:/admin/moniteurs";
    }

    // --------------------------------------------------------------- eleves

    @GetMapping("/eleves")
    public String students(@RequestParam(value = "club", required = false) Long clubId,
                           @RequestParam(value = "groupe", required = false) Long groupId,
                           Model model) {
        Club club = support.prepare(model, clubId);
        model.addAttribute("groups", clubService.groupsOf(club));
        model.addAttribute("selectedGroupId", groupId);
        model.addAttribute("students", groupId == null
                ? studentRepository.findByClubId(club.getId())
                : studentRepository.findByGroupIdAndActiveTrueOrderByLastNameAscFirstNameAsc(groupId));
        return "admin/eleves";
    }

    @GetMapping("/eleves/nouveau")
    public String newStudent(@RequestParam(value = "club", required = false) Long clubId,
                             @RequestParam(value = "groupe", required = false) Long groupId,
                             Model model) {
        Club club = support.prepare(model, clubId);
        StudentForm form = new StudentForm();
        form.setGroupId(groupId);
        model.addAttribute("studentForm", form);
        model.addAttribute("groups", clubService.groupsOf(club));
        return "admin/eleve-formulaire";
    }

    @GetMapping("/eleves/{id}")
    public String editStudent(@PathVariable Long id, Model model) {
        Student student = studentService.require(id);
        Club club = support.prepare(model, student.getGroup().getClub().getId());
        model.addAttribute("studentForm", StudentForm.of(student));
        model.addAttribute("student", student);
        model.addAttribute("groups", clubService.groupsOf(club));
        return "admin/eleve-formulaire";
    }

    @PostMapping("/eleves")
    public String saveStudent(@Valid @ModelAttribute("studentForm") StudentForm form,
                              BindingResult binding,
                              Model model,
                              RedirectAttributes redirect) {
        if (form.getGroupId() == null) {
            binding.rejectValue("groupId", "required", "Le groupe est obligatoire");
        }
        if (binding.hasErrors()) {
            Club club = support.prepare(model, null);
            model.addAttribute("groups", clubService.groupsOf(club));
            return "admin/eleve-formulaire";
        }
        if (form.getId() == null) {
            studentService.create(form, currentUser.requireMonitor());
            redirect.addFlashAttribute("info", "Eleve ajoute.");
        } else {
            studentService.update(form.getId(), form);
            redirect.addFlashAttribute("info", "Eleve mis a jour.");
        }
        return "redirect:/admin/eleves";
    }

    @PostMapping("/eleves/{id}/supprimer")
    public String deleteStudent(@PathVariable Long id, RedirectAttributes redirect) {
        studentService.delete(id);
        redirect.addFlashAttribute("info", "Eleve supprime.");
        return "redirect:/admin/eleves";
    }

    @PostMapping("/eleves/{id}/desactiver")
    public String deactivateStudent(@PathVariable Long id, RedirectAttributes redirect) {
        studentService.deactivate(id);
        redirect.addFlashAttribute("info", "Eleve desactive : son historique est conserve.");
        return "redirect:/admin/eleves";
    }

    /** Un administrateur de club ne peut pas creer de sysadmin. */
    private java.util.List<Role> availableRoles() {
        return currentUser.requirePrincipal().isSysadmin()
                ? java.util.List.of(Role.MONITOR, Role.CLUB_ADMIN, Role.SYSADMIN)
                : java.util.List.of(Role.MONITOR, Role.CLUB_ADMIN);
    }
}
