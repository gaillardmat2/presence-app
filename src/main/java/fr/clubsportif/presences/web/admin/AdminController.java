package fr.clubsportif.presences.web.admin;

import fr.clubsportif.presences.domain.Club;
import fr.clubsportif.presences.domain.Monitor;
import fr.clubsportif.presences.domain.TrainingGroup;
import fr.clubsportif.presences.repository.StudentRepository;
import fr.clubsportif.presences.security.AccessGuard;
import fr.clubsportif.presences.security.CurrentUser;
import fr.clubsportif.presences.service.ClubService;
import fr.clubsportif.presences.service.ClubSignatureService;
import fr.clubsportif.presences.service.MonitorService;
import fr.clubsportif.presences.service.StudentService;
import fr.clubsportif.presences.web.form.ClubForm;
import fr.clubsportif.presences.web.form.GroupForm;
import jakarta.validation.Valid;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Administration : tableau de bord, clubs et groupes. */
@Controller
@RequestMapping("/admin")
public class AdminController {

    private final ClubService clubService;
    private final MonitorService monitorService;
    private final StudentService studentService;
    private final StudentRepository studentRepository;
    private final AdminSupport support;
    private final CurrentUser currentUser;
    private final AccessGuard guard;
    private final fr.clubsportif.presences.service.DeletionService deletionService;
    private final ClubSignatureService signatures;

    public AdminController(ClubService clubService,
                           MonitorService monitorService,
                           StudentService studentService,
                           StudentRepository studentRepository,
                           AdminSupport support,
                           CurrentUser currentUser,
                           AccessGuard guard,
                           fr.clubsportif.presences.service.DeletionService deletionService,
                           ClubSignatureService signatures) {
        this.clubService = clubService;
        this.monitorService = monitorService;
        this.studentService = studentService;
        this.studentRepository = studentRepository;
        this.support = support;
        this.currentUser = currentUser;
        this.guard = guard;
        this.deletionService = deletionService;
        this.signatures = signatures;
    }

    @GetMapping
    public String dashboard(@RequestParam(value = "club", required = false) Long clubId, Model model) {
        Club club = support.prepare(model, clubId);
        var groups = clubService.groupsOf(club);
        model.addAttribute("groups", groups);
        model.addAttribute("monitors", monitorService.ofClub(club));
        model.addAttribute("studentCount", studentRepository.findByClubId(club.getId()).size());
        model.addAttribute("groupsWithoutResponsible",
                groups.stream().filter(group -> group.getResponsibleMonitor() == null).toList());
        return "admin/tableau-de-bord";
    }

    // ----------------------------------------------------------------- clubs

    /**
     * Un administrateur de club ne voit ici que le sien. La liste complete est
     * reservee a l'administrateur systeme : le nom, la ville et l'adresse de
     * contact des autres clubs ne le regardent pas.
     */
    @GetMapping("/clubs")
    public String clubs(Model model) {
        List<Club> visibles = new ArrayList<>();
        for (Club club : clubService.allClubs()) {
            if (guard.canAccessClub(club.getId())) {
                visibles.add(club);
            }
        }
        Map<Long, Long> elevesParClub = new LinkedHashMap<>();
        for (Club club : visibles) {
            elevesParClub.put(club.getId(),
                    studentRepository.countByGroup_Club_IdAndActiveTrue(club.getId()));
        }
        model.addAttribute("clubs", visibles);
        model.addAttribute("elevesParClub", elevesParClub);
        model.addAttribute("isSysadmin", currentUser.requirePrincipal().isSysadmin());
        return "admin/clubs";
    }

    @GetMapping("/clubs/nouveau")
    public String newClub(Model model) {
        // Seul le sysadmin cree un club : autant refuser l'ecran, plutot que de
        // laisser remplir un formulaire dont l'enregistrement sera rejete.
        guard.requireSysadmin();
        model.addAttribute("clubForm", new ClubForm());
        return "admin/club-formulaire";
    }

    @GetMapping("/clubs/{id}")
    public String editClub(@PathVariable Long id, Model model) {
        // L'enregistrement etait deja garde ; l'ouverture ne l'etait pas, et
        // laissait lire la fiche d'un autre club.
        guard.requireClubAccess(id);
        model.addAttribute("clubForm", ClubForm.of(clubService.requireClub(id)));
        preparerSignature(model, id);
        return "admin/club-formulaire";
    }

    @PostMapping("/clubs")
    public String saveClub(@Valid @ModelAttribute("clubForm") ClubForm form,
                           BindingResult binding,
                           Model model,
                           RedirectAttributes redirect) {
        if (binding.hasErrors()) {
            preparerSignature(model, form.getId());
            return "admin/club-formulaire";
        }
        // Un refus du metier revient EN ROUGE SUR LA FICHE, avec la saisie
        // intacte. Sur la page d'erreur generale, le seul bouton ramene a
        // l'accueil : on perdrait le nom, l'adresse, l'IBAN et les mutualites
        // pour une case a cocher.
        try {
            if (form.getId() == null) {
                clubService.createClub(form);
                redirect.addFlashAttribute("info", "Club cree.");
            } else {
                clubService.updateClub(form.getId(), form);
                redirect.addFlashAttribute("info", "Club mis a jour.");
            }
        } catch (org.springframework.web.server.ResponseStatusException e) {
            model.addAttribute("error", e.getReason() == null
                    ? "Le club n'a pas pu etre enregistre." : e.getReason());
            preparerSignature(model, form.getId());
            return "admin/club-formulaire";
        }
        return "redirect:/admin/clubs";
    }

    /**
     * La signature reprise sur les conventions de volontariat.
     *
     * <p>L'adresse est sous {@code /admin}, donc deja reservee au gerant et a
     * l'administrateur systeme. {@code requireClubAccess} tranche en plus le
     * club : un gerant ne remplace pas la signature d'un club qui n'est pas
     * le sien. Le service refait ce controle a l'ecriture.</p>
     */
    @GetMapping("/clubs/{id}/signature")
    public ResponseEntity<byte[]> signature(@PathVariable Long id) {
        guard.requireClubAccess(id);
        var signature = signatures.trouver(id);
        if (signature.isEmpty()) {
            return ResponseEntity.notFound().build();
        }
        var trouvee = signature.get();
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(
                        trouvee.getContentType() == null ? "image/png" : trouvee.getContentType()))
                .cacheControl(CacheControl.maxAge(Duration.ofDays(30)).cachePrivate())
                .body(trouvee.getData());
    }

    @PostMapping("/clubs/{id}/signature")
    public String importerSignature(@PathVariable Long id,
                                    @RequestParam("fichier") MultipartFile fichier,
                                    RedirectAttributes redirect) {
        try {
            signatures.enregistrer(id, fichier);
            redirect.addFlashAttribute("info", "Signature du club enregistrée.");
        } catch (ResponseStatusException e) {
            if (e.getStatusCode().value() == 403) {
                throw e;
            }
            redirect.addFlashAttribute("error", e.getReason() == null
                    ? "La signature n'a pas pu être enregistrée." : e.getReason());
        }
        return "redirect:/admin/clubs/" + id;
    }

    @PostMapping("/clubs/{id}/signature/retirer")
    public String retirerSignature(@PathVariable Long id, RedirectAttributes redirect) {
        signatures.retirer(id);
        redirect.addFlashAttribute("info", "Signature du club retirée.");
        return "redirect:/admin/clubs/" + id;
    }

    /** L'apercu de la fiche : ce qui partira dans le classeur, ou rien. */
    private void preparerSignature(Model model, Long clubId) {
        if (clubId == null) {
            model.addAttribute("signaturePresente", false);
            model.addAttribute("signatureVersion", 0L);
            return;
        }
        var signature = signatures.trouver(clubId);
        model.addAttribute("signaturePresente", signature.isPresent());
        model.addAttribute("signatureVersion",
                signature.map(s -> s.getUpdatedAt().getEpochSecond()).orElse(0L));
    }

    @PostMapping("/clubs/{id}/supprimer")
    public String deleteClub(@PathVariable Long id, RedirectAttributes redirect) {
        try {
            clubService.deleteClub(id);
            redirect.addFlashAttribute("info", "Club supprime.");
        } catch (org.springframework.web.server.ResponseStatusException e) {
            // Le refus n'est plus un cul-de-sac : il renvoie vers la fermeture
            // avec archive, qui sait supprimer un club qui a servi.
            redirect.addFlashAttribute("error", e.getReason()
                    + " Pour le fermer malgre tout, utilisez « Fermer le club » : "
                    + "une sauvegarde est prise et telechargeable avant la suppression.");
        }
        return "redirect:/admin/clubs";
    }

    // ------------------------------------------- fermeture d'un club qui a servi

    /**
     * L'ecran de confirmation. Il dit ce que la fermeture emporte, chiffre par
     * chiffre, et demande de recopier le nom du club : un club se ferme une
     * fois, et le geste doit couter plus qu'un clic reflexe.
     */
    @GetMapping("/clubs/{id}/fermer")
    public String closeClubPage(@PathVariable Long id, Model model) {
        guard.requireSysadmin();
        model.addAttribute("club", clubService.requireClub(id));
        model.addAttribute("apercu", deletionService.clubPreview(id));
        return "admin/club-fermeture";
    }

    @PostMapping("/clubs/{id}/fermer")
    public String closeClub(@PathVariable Long id,
                            @RequestParam(value = "confirmation", required = false) String confirmation,
                            RedirectAttributes redirect) {
        guard.requireSysadmin();
        var club = clubService.requireClub(id);
        if (confirmation == null || !confirmation.trim().equalsIgnoreCase(club.getName())) {
            redirect.addFlashAttribute("error",
                    "Le nom recopie ne correspond pas : rien n'a ete supprime.");
            return "redirect:/admin/clubs/" + id + "/fermer";
        }
        var resultat = deletionService.supprimerClub(id, currentUser.requireMonitor().getFullName());
        redirect.addFlashAttribute("resultat", resultat);
        return "redirect:/admin/clubs/ferme";
    }

    /** L'ecran d'apres : ce qui a ete supprime, et le lien de la sauvegarde. */
    @GetMapping("/clubs/ferme")
    public String closedClub(Model model) {
        guard.requireSysadmin();
        if (!model.containsAttribute("resultat")) {
            return "redirect:/admin/clubs";
        }
        return "admin/club-ferme";
    }

    // --------------------------------------------------------------- groupes

    @GetMapping("/groupes")
    public String groups(@RequestParam(value = "club", required = false) Long clubId, Model model) {
        Club club = support.prepare(model, clubId);
        var groups = clubService.groupsOf(club);
        Map<Long, Long> elevesParGroupe = new LinkedHashMap<>();
        for (TrainingGroup group : groups) {
            elevesParGroupe.put(group.getId(), studentRepository.countByGroupAndActiveTrue(group));
        }
        model.addAttribute("groups", groups);
        model.addAttribute("elevesParGroupe", elevesParGroupe);
        model.addAttribute("elevesDuClub",
                studentRepository.countByGroup_Club_IdAndActiveTrue(club.getId()));
        return "admin/groupes";
    }

    @GetMapping("/groupes/nouveau")
    public String newGroup(@RequestParam(value = "club", required = false) Long clubId, Model model) {
        Club club = support.prepare(model, clubId);
        GroupForm form = new GroupForm();
        form.setClubId(club.getId());
        model.addAttribute("groupForm", form);
        model.addAttribute("candidates", java.util.List.of());
        return "admin/groupe-formulaire";
    }

    @GetMapping("/groupes/{id}")
    public String editGroup(@PathVariable Long id, Model model) {
        TrainingGroup group = clubService.requireGroup(id);
        support.prepare(model, group.getClub().getId());
        model.addAttribute("groupForm", GroupForm.of(group));
        carteDuGroupe(model, group);
        return "admin/groupe-formulaire";
    }

    /**
     * Tout ce que la fiche d'un groupe affiche autour du formulaire.
     *
     * <p>Ecrit une fois, appele par l'ouverture de la fiche <em>et</em> par le
     * retour d'une saisie refusee. Les deux chemins recopiaient la meme liste a
     * la main, et le second en avait oublie trois : apres un refus, la carte des
     * eleves, le bouton « M'ajouter » et l'inscription d'un moniteur
     * disparaissaient de l'ecran sans explication. Un ecran ne depend pas de la
     * porte par laquelle on y arrive.</p>
     */
    private void carteDuGroupe(Model model, TrainingGroup group) {
        model.addAttribute("group", group);
        // Le responsable se choisit parmi les moniteurs deja rattaches au groupe.
        model.addAttribute("candidates", monitorService.ofGroup(group));
        // Pour completer l'equipe : tous les moniteurs du club qui n'encadrent
        // pas deja ce groupe — et non plus les seuls moniteurs sans groupe,
        // liste qui rendait impossible d'ajouter au mardi celui du dimanche.
        model.addAttribute("attachables", monitorService.attachablesTo(group));
        model.addAttribute("fromOtherClubs", monitorService.outsideOf(group.getClub()));
        model.addAttribute("students", studentRepository
                .findByGroupIdAndActiveTrueOrderByLastNameAscFirstNameAsc(group.getId()));
        // Un moniteur suit parfois le cours qu'il n'encadre pas. L'inscrire
        // depuis ici evite de retaper son nom — et un nom retape est un doublon
        // en puissance.
        model.addAttribute("moniteursInscriptibles", studentService.moniteursInscriptibles(group));
        // Un administrateur qui encadre aussi peut se placer lui-meme, sans se
        // chercher dans les listes ci-dessus. Inutile s'il y est deja.
        Monitor moi = currentUser.requireMonitor();
        var membership = moi.membershipIn(group.getClub());
        model.addAttribute("peutSAjouter",
                guard.canAccessClub(group.getClub().getId())
                        && (membership == null || !membership.encadre(group.getId())));
    }

    @PostMapping("/groupes")
    public String saveGroup(@Valid @ModelAttribute("groupForm") GroupForm form,
                            BindingResult binding,
                            Model model,
                            RedirectAttributes redirect) {
        if (binding.hasErrors()) {
            support.prepare(model, form.getClubId());
            // La carte des moniteurs s'affiche des que le groupe existe : au
            // retour d'une saisie refusee, elle doit retrouver ses deux listes,
            // et non se vider a moitie.
            if (form.getId() == null) {
                model.addAttribute("candidates", java.util.List.of());
            } else {
                TrainingGroup group = clubService.requireGroup(form.getId());
                // Le club du GROUPE CHARGE, et non celui du formulaire : sans
                // cette garde, poster l'identifiant d'un groupe d'un autre club
                // avec un nom vide renvoyait la page en 200 avec son equipe
                // d'encadrement au complet.
                guard.requireClubAccess(group.getClub().getId());
                carteDuGroupe(model, group);
            }
            return "admin/groupe-formulaire";
        }
        // Un refus du metier — aucun jour, ou plus de deux — revient sur la
        // fiche avec la saisie intacte, comme pour le club.
        TrainingGroup saved;
        try {
            saved = form.getId() == null
                    ? clubService.createGroup(form)
                    : clubService.updateGroup(form.getId(), form);
        } catch (org.springframework.web.server.ResponseStatusException e) {
            support.prepare(model, form.getClubId());
            model.addAttribute("error", e.getReason() == null
                    ? "Le groupe n'a pas pu etre enregistre." : e.getReason());
            if (form.getId() == null) {
                model.addAttribute("candidates", java.util.List.of());
            } else {
                carteDuGroupe(model, clubService.requireGroup(form.getId()));
            }
            return "admin/groupe-formulaire";
        }
        redirect.addFlashAttribute("info", "Groupe « " + saved.getName() + " » enregistre.");

        // Le jour choisi peut sortir de la repartition des eleves du club. Le
        // dire ici, plutot que de laisser echouer chaque inscription plus tard
        // sur un message qui parle d'un ecran qu'on n'a pas ouvert.
        String reserve = clubService.joursHorsRepartition(saved);
        if (reserve != null) {
            redirect.addFlashAttribute("error", reserve);
        }
        return "redirect:/admin/groupes" + support.clubParam(saved.getClub());
    }

    /**
     * Rattache un moniteur au groupe, qu'il vienne de ce club ou d'un autre. Un
     * seul point d'entree pour les deux listes : le service accueille la personne
     * dans le club si elle n'y etait pas.
     */
    @PostMapping("/groupes/{id}/moniteurs")
    public String addGroupMonitor(@PathVariable Long id,
                                  @RequestParam("monitorId") Long monitorId,
                                  RedirectAttributes redirect) {
        monitorService.assignToGroup(id, monitorId);
        redirect.addFlashAttribute("info", "Moniteur rattache au groupe.");
        return "redirect:/admin/groupes/" + id;
    }

    /**
     * L'administrateur se place lui-meme dans ce groupe. Meme regle d'acces que
     * l'ecran « Mon profil » : {@code selfAssign} verifie le role et le club.
     */
    @PostMapping("/groupes/{id}/moniteurs/moi")
    public String addSelfToGroup(@PathVariable Long id, RedirectAttributes redirect) {
        TrainingGroup group = clubService.requireGroup(id);
        monitorService.selfAssign(currentUser.requireMonitor(), group.getClub().getId(), id);
        redirect.addFlashAttribute("info",
                "Vous encadrez maintenant le groupe " + group.getName() + ".");
        return "redirect:/admin/groupes/" + id;
    }

    @PostMapping("/groupes/{id}/moniteurs/{monitorId}/retirer")
    public String removeGroupMonitor(@PathVariable Long id,
                                     @PathVariable Long monitorId,
                                     RedirectAttributes redirect) {
        monitorService.removeFromGroup(id, monitorId);
        redirect.addFlashAttribute("info", "Moniteur retire du groupe.");
        return "redirect:/admin/groupes/" + id;
    }

    /**
     * Inscrit un moniteur comme eleve de ce groupe.
     *
     * <p>Le geste complet — creer la fiche, la rattacher a la personne — tient
     * dans une transaction de {@code StudentService}. Ici, on ne fait que dire
     * ce qui s'est passe.</p>
     */
    @PostMapping("/groupes/{id}/eleves/moniteur")
    public String inscrireMoniteur(@PathVariable Long id,
                                   @RequestParam("monitorId") Long monitorId,
                                   RedirectAttributes redirect) {
        var eleve = studentService.inscrireMoniteur(id, monitorId, currentUser.requireMonitor());
        redirect.addFlashAttribute("info", eleve.getFullName()
                + " est inscrit comme eleve de ce groupe. Sa fiche eleve et son compte "
                + "moniteur designent la meme personne : le grade est commun aux deux.");
        return "redirect:/admin/groupes/" + id;
    }

    @PostMapping("/groupes/{id}/supprimer")
    public String deleteGroup(@PathVariable Long id, RedirectAttributes redirect) {
        TrainingGroup group = clubService.requireGroup(id);
        String suffix = support.clubParam(group.getClub());
        clubService.deleteGroup(id);
        redirect.addFlashAttribute("info", "Groupe supprime.");
        return "redirect:/admin/groupes" + suffix;
    }
}
