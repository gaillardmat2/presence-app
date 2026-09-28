package fr.clubsportif.presences.web.admin;

import fr.clubsportif.presences.domain.AlertRecipient;
import fr.clubsportif.presences.domain.CashCategory;
import fr.clubsportif.presences.domain.CashDirection;
import fr.clubsportif.presences.domain.Club;
import fr.clubsportif.presences.domain.ClubMembership;
import fr.clubsportif.presences.domain.Monitor;
import fr.clubsportif.presences.domain.Role;
import fr.clubsportif.presences.domain.SystemSetting;
import fr.clubsportif.presences.repository.AlertRecipientRepository;
import fr.clubsportif.presences.repository.MonitorRepository;
import fr.clubsportif.presences.security.AccessGuard;
import fr.clubsportif.presences.service.AccountJournal;
import fr.clubsportif.presences.service.AlertService;
import fr.clubsportif.presences.service.MonitorService;
import fr.clubsportif.presences.service.PlanComptableService;
import fr.clubsportif.presences.service.SettingsService;
import fr.clubsportif.presences.web.form.AlertRecipientForm;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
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
    private final AccountJournal journal;
    private final PlanComptableService planComptable;

    public AdminSettingsController(AlertRecipientRepository recipientRepository,
                                   MonitorRepository monitorRepository,
                                   MonitorService monitorService,
                                   SettingsService settingsService,
                                   AlertService alertService,
                                   AdminSupport support,
                                   AccessGuard guard,
                                   AccountJournal journal,
                                   PlanComptableService planComptable) {
        this.recipientRepository = recipientRepository;
        this.monitorRepository = monitorRepository;
        this.monitorService = monitorService;
        this.settingsService = settingsService;
        this.alertService = alertService;
        this.support = support;
        this.guard = guard;
        this.journal = journal;
        this.planComptable = planComptable;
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
        // Le club etait verifie, la ligne modifiee ne l'etait pas : poster
        // l'identifiant d'un destinataire d'un autre club le rattachait au sien,
        // et ce club cessait silencieusement de recevoir ses alertes. On ne
        // reprend une ligne existante que si elle appartient deja a ce club.
        AlertRecipient recipient = new AlertRecipient();
        if (form.getId() != null) {
            AlertRecipient existant = recipientRepository.findById(form.getId()).orElse(null);
            if (existant != null) {
                if (existant.getClub() == null || !existant.getClub().getId().equals(club.getId())) {
                    throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                            "Ce destinataire ne releve pas de ce club");
                }
                recipient = existant;
            }
        }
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

        // Les administrateurs systeme ne dependent d'aucun club : ils sont
        // presentes a part, avec le nombre de places restantes.
        model.addAttribute("sysadmins", monitorService.sysadmins());
        // Tous les moniteurs, et pas seulement les gerants du club affiche :
        // le role systeme ne porte sur aucun club. La liste n'est construite
        // que pour un sysadmin — lui seul voit ce bloc et lui seul peut nommer.
        // guard, et non un CurrentUser : ce controleur n'en a pas, et
        // nommablesSysadmin() exige le role — l'appeler pour un administrateur
        // de club leverait un 403 sur une page a laquelle il a droit.
        model.addAttribute("nommablesSysadmin",
                guard.isSysadmin() ? monitorService.nommablesSysadmin() : java.util.List.of());
        model.addAttribute("sysadminLimit", MonitorService.SYSADMIN_LIMIT);
        model.addAttribute("sysadminSlotsLeft", monitorService.sysadminSlotsLeft());

        // Le conseil d'administration de l'ASBL. Ni un echelon de plus dans la
        // hierarchie, ni une liste de gerants : un role a part, qui n'ouvre que
        // le depot du CA. Il se donne par un gerant du club, sans passer par
        // l'administrateur systeme — le secretaire d'une ASBL n'a pas a
        // telephoner a l'informaticien apres chaque election.
        model.addAttribute("membresCa", monitorService.membresDuCa());
        model.addAttribute("nommablesCa", monitorService.nommablesCa());
        return "admin/administrateurs";
    }

    @PostMapping("/administrateurs/conseil")
    public String nommerAuConseil(@RequestParam("monitorId") Long monitorId,
                                  @RequestParam(value = "club", required = false) Long clubId,
                                  RedirectAttributes redirect) {
        try {
            monitorService.setBoardMember(monitorId, true);
            redirect.addFlashAttribute("info", "Siege au conseil accorde : le depot du CA lui est ouvert.");
        } catch (org.springframework.web.server.ResponseStatusException e) {
            redirect.addFlashAttribute("error", e.getReason());
        }
        return "redirect:/admin/administrateurs" + (clubId == null ? "" : "?club=" + clubId);
    }

    @PostMapping("/administrateurs/conseil/{id}/retirer")
    public String retirerDuConseil(@PathVariable Long id,
                                   @RequestParam(value = "club", required = false) Long clubId,
                                   RedirectAttributes redirect) {
        try {
            monitorService.setBoardMember(id, false);
            redirect.addFlashAttribute("info", "Siege au conseil retire.");
        } catch (org.springframework.web.server.ResponseStatusException e) {
            redirect.addFlashAttribute("error", e.getReason());
        }
        return "redirect:/admin/administrateurs" + (clubId == null ? "" : "?club=" + clubId);
    }

    /**
     * L'administration se donne <strong>club par club</strong> : c'est
     * l'appartenance a ce club qui passe au role d'administrateur, pas le compte.
     */
    @PostMapping("/administrateurs")
    public String grantAdmin(@RequestParam("monitorId") Long monitorId,
                             @RequestParam(value = "club", required = false) Long clubId,
                             RedirectAttributes redirect) {
        Club club = support.resolveClub(clubId);
        // Le compte est garde, pas seulement le club : un administrateur
        // systeme ne change de role que par un administrateur systeme.
        Monitor monitor = monitorService.requireManageable(monitorId);
        ClubMembership membership = requireMembership(monitor, club);
        membership.setRole(Role.CLUB_ADMIN);
        monitorRepository.save(monitor);
        journal.recordAdmin(monitor,
                "Vous administrez desormais le club " + club.getName() + ".");
        redirect.addFlashAttribute("info",
                monitor.getFullName() + " administre maintenant " + club.getName() + ".");
        return "redirect:/admin/administrateurs" + support.clubParam(club);
    }

    @PostMapping("/administrateurs/{id}/retirer")
    public String revokeAdmin(@PathVariable Long id,
                              @RequestParam(value = "club", required = false) Long clubId,
                              RedirectAttributes redirect) {
        Club club = support.resolveClub(clubId);
        Monitor monitor = monitorService.requireManageable(id);
        ClubMembership membership = requireMembership(monitor, club);
        membership.setRole(Role.MONITOR);
        monitorRepository.save(monitor);
        journal.recordAdmin(monitor,
                "Vous n'administrez plus le club " + club.getName() + ".");
        redirect.addFlashAttribute("info",
                "Administration de " + club.getName() + " retiree a " + monitor.getFullName() + ".");
        return "redirect:/admin/administrateurs" + support.clubParam(club);
    }

    // ----------------------------------------------- administrateurs systeme

    @PostMapping("/administrateurs/systeme")
    public String grantSysadmin(@RequestParam("monitorId") Long monitorId, RedirectAttributes redirect) {
        Monitor monitor = monitorService.require(monitorId);
        monitorService.setSysadmin(monitorId, true);
        redirect.addFlashAttribute("info",
                monitor.getFullName() + " est maintenant administrateur systeme.");
        return "redirect:/admin/administrateurs";
    }

    @PostMapping("/administrateurs/systeme/{id}/retirer")
    public String revokeSysadmin(@PathVariable Long id, RedirectAttributes redirect) {
        Monitor monitor = monitorService.require(id);
        monitorService.setSysadmin(id, false);
        redirect.addFlashAttribute("info",
                monitor.getFullName() + " n'est plus administrateur systeme.");
        return "redirect:/admin/administrateurs";
    }

    /** Le moniteur doit appartenir au club administre pour y changer de role. */
    private ClubMembership requireMembership(Monitor monitor, Club club) {
        guard.requireClubAccess(club.getId());
        ClubMembership membership = monitor.membershipIn(club.getId());
        if (membership == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    monitor.getFullName() + " n'appartient pas a " + club.getName() + ".");
        }
        return membership;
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

    // -------------------------------------------------------- plan comptable

    /**
     * Le plan comptable partage par tous les clubs : l'historique fige des
     * comptes 2022, complete des sous-categories ajoutees depuis. Reserve au
     * sysadmin, comme les autres reglages de cette section — voir
     * {@link fr.clubsportif.presences.domain.PlanComptableLine} pour le pourquoi.
     */
    @GetMapping("/plan-comptable")
    public String planComptable(Model model) {
        guard.requireSysadmin();
        // Les lignes historiques (le plan fige, sans les ajouts) et les lignes
        // ajoutees sont passees separement : l'ecran les affiche distinctement,
        // ce que le plan fusionne de PlanComptableService.tout() ne permet pas
        // de retrouver.
        model.addAttribute("historique", fr.clubsportif.presences.domain.PlanComptable.tout());
        model.addAttribute("ajoutees", planComptable.ajoutees());
        model.addAttribute("rubriquesRecette", CashCategory.of(CashDirection.RECETTE));
        model.addAttribute("rubriquesDepense", CashCategory.of(CashDirection.DEPENSE));
        return "admin/plan-comptable";
    }

    @PostMapping("/plan-comptable")
    public String ajouterLigne(@RequestParam("category") String category,
                               @RequestParam("label") String label,
                               RedirectAttributes redirect) {
        guard.requireSysadmin();
        CashCategory rubrique = CashCategory.parse(category);
        if (rubrique == null) {
            redirect.addFlashAttribute("error", "Choisissez une rubrique.");
            return "redirect:/admin/plan-comptable";
        }
        try {
            planComptable.ajouter(rubrique, label);
            redirect.addFlashAttribute("info",
                    "« " + label.trim() + " » ajoutee sous " + rubrique.getLabel() + ".");
        } catch (org.springframework.web.server.ResponseStatusException e) {
            // Erreur de saisie ordinaire (libelle vide ou deja present) : un
            // message et un retour au formulaire, pas une page d'erreur.
            redirect.addFlashAttribute("error", e.getReason());
        }
        return "redirect:/admin/plan-comptable";
    }

    @PostMapping("/plan-comptable/{id}/supprimer")
    public String retirerLigne(@PathVariable Long id, RedirectAttributes redirect) {
        guard.requireSysadmin();
        planComptable.retirer(id);
        redirect.addFlashAttribute("info", "Sous-categorie retiree.");
        return "redirect:/admin/plan-comptable";
    }
}
