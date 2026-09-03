package fr.clubsportif.presences.web.admin;

import fr.clubsportif.presences.domain.AlertRecipient;
import fr.clubsportif.presences.domain.Club;
import fr.clubsportif.presences.domain.Monitor;
import fr.clubsportif.presences.domain.Role;
import fr.clubsportif.presences.domain.SystemSetting;
import fr.clubsportif.presences.repository.AlertRecipientRepository;
import fr.clubsportif.presences.repository.MonitorRepository;
import fr.clubsportif.presences.security.AccessGuard;
import fr.clubsportif.presences.service.AlertService;
import fr.clubsportif.presences.service.MonitorService;
import fr.clubsportif.presences.service.SettingsService;
import fr.clubsportif.presences.web.form.AlertRecipientForm;
import jakarta.validation.Valid;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/**
 * Parametrage : destinataires des alertes, acces a l'administration, et
 * parametres systeme reserves au sysadmin.
 */
@Controller
@RequestMapping("/admin")
public class AdminSettingsController {

    private final AlertRecipientRepository recipientRepository;
    private final MonitorRepository monitorRepository;
    private final MonitorService monitorService;
    private final SettingsService settingsService;
    private final AlertService alertService;
    private final AdminSupport support;
    private final AccessGuard guard;

    public AdminSettingsController(AlertRecipientRepository recipientRepository,
                                   MonitorRepository monitorRepository,
                                   MonitorService monitorService,
                                   SettingsService settingsService,
                                   AlertService alertService,
                                   AdminSupport support,
                                   AccessGuard guard) {
        this.recipientRepository = recipientRepository;
        this.monitorRepository = monitorRepository;
        this.monitorService = monitorService;
        this.settingsService = settingsService;
        this.alertService = alertService;
        this.support = support;
        this.guard = guard;
    }

    // ------------------------------------------------- destinataires d'alerte

    @GetMapping("/destinataires")
    public String recipients(@RequestParam(value = "club", required = false) Long clubId, Model model) {
        Club club = support.prepare(model, clubId);
        model.addAttribute("recipients", recipientRepository.findByClubOrderByLabelAsc(club));
        AlertRecipientForm form = new AlertRecipientForm();
        form.setClubId(club.getId());
        model.addAttribute("recipientForm", form);
        model.addAttribute("threshold", settingsService.absenceThreshold(club));
        return "admin/destinataires";
    }

    @PostMapping("/destinataires")
    public String addRecipient(@Valid @ModelAttribute("recipientForm") AlertRecipientForm form,
                               BindingResult binding,
                               Model model,
                               RedirectAttributes redirect) {
        Club club = support.resolveClub(form.getClubId());
        if (binding.hasErrors()) {
            support.prepare(model, club.getId());
            model.addAttribute("recipients", recipientRepository.findByClubOrderByLabelAsc(club));
            model.addAttribute("threshold", settingsService.absenceThreshold(club));
            return "admin/destinataires";
        }
        AlertRecipient recipient = form.getId() == null
                ? new AlertRecipient()
                : recipientRepository.findById(form.getId()).orElse(new AlertRecipient());
        recipient.setClub(club);
        recipient.setLabel(form.getLabel().trim());
        recipient.setEmail(form.getEmail().trim().toLowerCase());
        recipient.setActive(form.isActive());
        recipientRepository.save(recipient);

        redirect.addFlashAttribute("info", "Destinataire enregistre.");
        return "redirect:/admin/destinataires" + support.clubParam(club);
    }

    @PostMapping("/destinataires/{id}/supprimer")
    public String deleteRecipient(@PathVariable Long id, RedirectAttributes redirect) {
        recipientRepository.findById(id).ifPresent(recipient -> {
            guard.requireClubAccess(recipient.getClub().getId());
            recipientRepository.delete(recipient);
        });
        redirect.addFlashAttribute("info", "Destinataire supprime.");
        return "redirect:/admin/destinataires";
    }

    // ------------------------------------------------ acces a l'administration

    @GetMapping("/administrateurs")
    public String admins(@RequestParam(value = "club", required = false) Long clubId, Model model) {
        Club club = support.prepare(model, clubId);
        model.addAttribute("admins", monitorService.currentAdmins(club));
        // Menu deroulant : uniquement les moniteurs qui ne sont pas encore administrateurs.
        model.addAttribute("assignable", monitorService.assignableAdmins(club));
        return "admin/administrateurs";
    }

    @PostMapping("/administrateurs")
    public String grantAdmin(@RequestParam("monitorId") Long monitorId, RedirectAttributes redirect) {
        Monitor monitor = monitorService.require(monitorId);
        guard.requireClubAccess(monitor.getClub().getId());
        monitor.setRole(Role.CLUB_ADMIN);
        monitorRepository.save(monitor);
        redirect.addFlashAttribute("info",
                monitor.getFullName() + " a maintenant acces a l'interface d'administration.");
        return "redirect:/admin/administrateurs" + support.clubParam(monitor.getClub());
    }

    @PostMapping("/administrateurs/{id}/retirer")
    public String revokeAdmin(@PathVariable Long id, RedirectAttributes redirect) {
        Monitor monitor = monitorService.require(id);
        guard.requireClubAccess(monitor.getClub().getId());
        if (monitor.getRole() == Role.SYSADMIN) {
            guard.requireSysadmin();
        }
        monitor.setRole(Role.MONITOR);
        monitorRepository.save(monitor);
        redirect.addFlashAttribute("info", "Acces a l'administration retire a " + monitor.getFullName() + ".");
        return "redirect:/admin/administrateurs" + support.clubParam(monitor.getClub());
    }

    // ------------------------------------------------------ parametres systeme

    @GetMapping("/systeme")
    public String system(Model model) {
        guard.requireSysadmin();
        model.addAttribute("settings", settingsService.all());
        model.addAttribute("threshold", settingsService.globalAbsenceThreshold());
        model.addAttribute("invitationDays", settingsService.invitationValidityDays());
        model.addAttribute("resetHours", settingsService.resetValidityHours());
        return "admin/systeme";
    }

    @PostMapping("/systeme")
    public String saveSystem(@RequestParam("threshold") int threshold,
                             @RequestParam("invitationDays") int invitationDays,
                             @RequestParam("resetHours") int resetHours,
                             RedirectAttributes redirect) {
        guard.requireSysadmin();
        if (threshold < 1 || threshold > 20) {
            redirect.addFlashAttribute("error", "Le seuil d'absences doit etre compris entre 1 et 20.");
            return "redirect:/admin/systeme";
        }
        settingsService.put(SystemSetting.ABSENCE_THRESHOLD_WEEKS, String.valueOf(threshold), null);
        settingsService.put(SystemSetting.INVITATION_VALIDITY_DAYS, String.valueOf(Math.max(1, invitationDays)), null);
        settingsService.put(SystemSetting.RESET_VALIDITY_HOURS, String.valueOf(Math.max(1, resetHours)), null);
        redirect.addFlashAttribute("info", "Parametres systeme enregistres.");
        return "redirect:/admin/systeme";
    }

    /** Relance manuelle du calcul des alertes, utile apres un changement de seuil. */
    @PostMapping("/systeme/recalculer")
    public String recompute(RedirectAttributes redirect) {
        guard.requireSysadmin();
        alertService.evaluateAll(java.time.LocalDate.now());
        redirect.addFlashAttribute("info", "Alertes recalculees.");
        return "redirect:/admin/systeme";
    }
}
