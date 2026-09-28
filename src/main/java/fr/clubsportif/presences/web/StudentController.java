package fr.clubsportif.presences.web;

import fr.clubsportif.presences.domain.Belt;
import fr.clubsportif.presences.domain.BeltCategory;
import fr.clubsportif.presences.domain.Monitor;
import fr.clubsportif.presences.domain.Student;
import fr.clubsportif.presences.domain.TrainingGroup;
import fr.clubsportif.presences.repository.TrainingGroupRepository;
import fr.clubsportif.presences.security.AccessGuard;
import fr.clubsportif.presences.security.CurrentUser;
import fr.clubsportif.presences.service.AccountJournal;
import fr.clubsportif.presences.service.AttendanceService;
import fr.clubsportif.presences.service.ProfilePhotoService;
import fr.clubsportif.presences.service.StudentService;
import fr.clubsportif.presences.web.form.StudentForm;
import jakarta.validation.Valid;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.time.Duration;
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
    private final ProfilePhotoService photoService;
    private final fr.clubsportif.presences.service.StudentExportService exportService;
    private final fr.clubsportif.presences.service.CotisationService cotisationService;
    private final fr.clubsportif.presences.service.SharedPageVersionService pageVersions;

    public StudentController(StudentService studentService,
                             AttendanceService attendanceService,
                             CurrentUser currentUser,
                             AccessGuard guard,
                             TrainingGroupRepository groupRepository,
                             AccountJournal journal,
                             ProfilePhotoService photoService,
                             fr.clubsportif.presences.service.StudentExportService exportService,
                             fr.clubsportif.presences.service.CotisationService cotisationService,
                             fr.clubsportif.presences.service.SharedPageVersionService pageVersions) {
        this.studentService = studentService;
        this.attendanceService = attendanceService;
        this.currentUser = currentUser;
        this.guard = guard;
        this.groupRepository = groupRepository;
        this.journal = journal;
        this.photoService = photoService;
        this.exportService = exportService;
        this.cotisationService = cotisationService;
        this.pageVersions = pageVersions;
    }

    // ------------------------------------------------------------- exports

    /**
     * La liste du groupe en classeur.
     *
     * <p>{@code groupeChoisi} porte la garde : hors administration, on n'exporte
     * que les groupes qu'on encadre soi-meme — la liste comprend les
     * coordonnees des familles.</p>
     */
    @GetMapping("/export.xlsx")
    public ResponseEntity<byte[]> exporter(@RequestParam(value = "groupe", required = false) Long groupId,
                                           @RequestParam(value = "saison", required = false) Integer saison) {
        Monitor monitor = requireGroupMonitor();
        TrainingGroup group = groupeChoisi(monitor, groupId);
        int annee = cotisationService.saison(saison);
        byte[] classeur = exportService.classeur(group.getClub(),
                List.of(exportService.bloc(group, annee)), annee);
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(
                        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .header("Content-Disposition", "attachment; filename=\""
                        + exportService.nomDeFichier(group.getName(), annee) + "\"")
                .body(classeur);
    }

    /** La meme liste, mise en page pour le papier. */
    @GetMapping("/impression")
    public String imprimer(@RequestParam(value = "groupe", required = false) Long groupId,
                           @RequestParam(value = "saison", required = false) Integer saison,
                           Model model) {
        Monitor monitor = requireGroupMonitor();
        TrainingGroup group = groupeChoisi(monitor, groupId);
        int annee = cotisationService.saison(saison);
        model.addAttribute("club", group.getClub());
        model.addAttribute("blocs", List.of(exportService.bloc(group, annee)));
        model.addAttribute("saisonLibelle", fr.clubsportif.presences.domain.Season.label(annee));
        model.addAttribute("retour", "/eleves?groupe=" + group.getId());
        return "eleves/impression";
    }

    @GetMapping
    public String list(@RequestParam(value = "groupe", required = false) Long groupId, Model model) {
        Monitor monitor = requireGroupMonitor();
        TrainingGroup group = groupeChoisi(monitor, groupId);
        model.addAttribute("group", group);
        model.addAttribute("students", studentService.ofGroup(group));
        // Les retires restent a portee de main : un « Retirer du groupe » pris
        // pour « Enregistrer » ne doit pas obliger a passer par l'administration.
        model.addAttribute("retires", studentService.retiresDuGroupe(group));
        model.addAttribute("peutModifier", guard.canEditStudentRecord(group.getId()));
        model.addAttribute("mesGroupes", monitor.getMesGroupes());
        model.addAttribute("groupeCourant", group.getId());
        model.addAttribute("selecteurAction", "/eleves");
        model.addAttribute("liveEmpreinte", pageVersions.elevesDuGroupe(group.getId()));
        model.addAttribute("liveUrl", "/live/eleves?groupe=" + group.getId());
        return "eleves/liste";
    }

    /**
     * Le groupe demande, ou le rattachement a defaut.
     *
     * <p>La garde est {@code requireOwnGroup} et non {@code requireGroupAccess} :
     * hors de l'administration, on n'agit que sur les groupes qu'on encadre
     * soi-meme, meme quand on est administrateur du club. C'est la regle qui
     * vaut deja pour le retrait d'un eleve, et elle connait desormais les
     * groupes encadres en plus.</p>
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

    @GetMapping("/nouveau")
    public String createForm(@RequestParam(value = "groupe", required = false) Long groupId, Model model) {
        Monitor monitor = requireGroupMonitor();
        TrainingGroup group = groupeChoisi(monitor, groupId);
        StudentForm form = new StudentForm();
        form.setGroupId(group.getId());
        model.addAttribute("studentForm", form);
        model.addAttribute("group", group);
        return "eleves/formulaire";
    }

    @PostMapping("/nouveau")
    public String create(@Valid @ModelAttribute("studentForm") StudentForm form,
                         BindingResult binding,
                         @RequestParam(value = "photo", required = false) MultipartFile photo,
                         Model model,
                         RedirectAttributes redirect) {
        Monitor monitor = requireGroupMonitor();
        // Un moniteur inscrit dans l'un des groupes QU'IL ENCADRE. Le groupe
        // etait force au rattachement : depuis le sondage du mardi, « Ajouter un
        // eleve » aurait inscrit l'enfant dans le groupe du dimanche, sans le
        // dire. groupeChoisi refuse tout groupe qui n'est pas le sien.
        TrainingGroup group = groupeChoisi(monitor, form.getGroupId());
        form.setGroupId(group.getId());
        if (binding.hasErrors()) {
            model.addAttribute("group", group);
            return "eleves/formulaire";
        }
        Student student = studentService.create(form, monitor);
        String souci = enregistrerPhoto(student, photo);
        journal.recordOwn(monitor, "Vous avez inscrit " + student.getFullName()
                + " dans le groupe " + group.getName() + ".");
        if (souci != null) {
            redirect.addFlashAttribute("error", souci);
        }
        redirect.addFlashAttribute("info", student.getFullName() + " a ete ajoute au groupe.");
        // Apres creation, la fiche de l'eleve est la page logique du formulaire.
        return "redirect:/eleves/" + student.getId();
    }

    @GetMapping("/{id}")
    public String detail(@PathVariable Long id, Model model) {
        guard.requireStudentAccess(id);
        Student student = studentService.require(id);
        model.addAttribute("student", student);
        model.addAttribute("history", attendanceService.history(student, 12));
        // Le bouton « Modifier la fiche » suit ce droit-la, et non le seul
        // statut de responsable : un administrateur du club a le meme.
        model.addAttribute("peutModifier",
                guard.canEditStudentRecord(student.getGroup().getId()));
        // Meme droit que pour le retrait : qui encadre le groupe.
        model.addAttribute("peutReactiver",
                !student.isActive() && guard.encadre(student.getGroup().getId()));
        grade(model, student, "/eleves/" + student.getId());
        model.addAttribute("liveEmpreinte", pageVersions.ficheEleve(student.getId()));
        model.addAttribute("liveUrl", "/live/eleves/" + student.getId());
        return "eleves/fiche";
    }

    @GetMapping("/{id}/modifier")
    public String editForm(@PathVariable Long id, Model model) {
        guard.requireStudentAccess(id);
        Student student = studentService.require(id);
        // Le responsable du groupe, ou un administrateur du club : les autres
        // moniteurs inscrivent et retirent, mais ne retouchent pas une fiche.
        guard.requireEditStudentRecord(student.getGroup().getId());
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
                       @RequestParam(value = "photo", required = false) MultipartFile photo,
                       Model model,
                       RedirectAttributes redirect) {
        guard.requireStudentAccess(id);
        Student student = studentService.require(id);
        guard.requireEditStudentRecord(student.getGroup().getId());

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
        String souci = enregistrerPhoto(student, photo);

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
        redirect.addFlashAttribute(souci == null ? "info" : "error",
                souci == null ? "Fiche mise a jour." : souci);
        return "redirect:/eleves/" + id;
    }

    /**
     * Sert la photo d'un eleve.
     *
     * <p>Contrairement a celle d'un moniteur, elle n'est pas visible de toute
     * personne connectee : ce sont des mineurs, et leur visage ne regarde que
     * les encadrants de leur groupe. {@code requireStudentAccess} borne donc la
     * route exactement comme la fiche elle-meme.</p>
     *
     * <p>L'URL porte un parametre de version ; la reponse peut donc etre mise en
     * cache longuement, et le cache tombe des que la photo change.</p>
     */
    @GetMapping("/{id}/photo")
    public ResponseEntity<byte[]> photo(@PathVariable Long id) {
        guard.requireStudentAccess(id);
        var photo = photoService.findStudent(id);
        if (photo.isEmpty()) {
            return ResponseEntity.notFound().build();
        }
        var trouvee = photo.get();
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(trouvee.getContentType()))
                .cacheControl(CacheControl.maxAge(Duration.ofDays(30)).cachePrivate())
                .body(trouvee.getData());
    }

    @PostMapping("/{id}/photo/supprimer")
    public String removePhoto(@PathVariable Long id, RedirectAttributes redirect) {
        guard.requireStudentAccess(id);
        Student student = studentService.require(id);
        guard.requireEditStudentRecord(student.getGroup().getId());
        if (student.hasPhoto()) {
            photoService.delete(student);
            redirect.addFlashAttribute("info", "Photo retiree.");
        }
        return "redirect:/eleves/" + id;
    }

    /**
     * Depose la photo si un fichier est arrive. Le refus d'une image ne doit pas
     * annuler l'inscription ou la modification, deja enregistrees : la fiche est
     * gardee, et le message dit ce qui n'est pas passe.
     *
     * @return le message d'erreur, ou null si tout va bien
     */
    /**
     * De quoi alimenter la carte du grade. Les listes viennent d'ici et non du
     * gabarit : un {@code T(Belt)} dans une expression est refuse des qu'elle
     * est evaluee en contexte restreint, et l'erreur ne se voit qu'en
     * production.
     */
    private void grade(Model model, Student student, String retour) {
        model.addAttribute("beltCategories", BeltCategory.values());
        model.addAttribute("beltsEnfant", Belt.of(BeltCategory.ENFANT));
        model.addAttribute("beltsAdulte", Belt.of(BeltCategory.ADULTE));
        model.addAttribute("historiqueGrades", studentService.beltHistory(student));
        model.addAttribute("peutModifierGrade", guard.canEditBelt(student.getGroup().getId()));
        model.addAttribute("retourGrade", retour);
    }

    /**
     * Enregistre un grade. Tout moniteur du groupe y a droit : c'est lui qui
     * assiste au passage, et l'obliger a passer par un administrateur aurait
     * garanti des fiches vides.
     */
    @PostMapping("/{id}/grade")
    public String setBelt(@PathVariable Long id,
                          @RequestParam(value = "beltCategory", required = false) String categorie,
                          @RequestParam(value = "belt", required = false) String ceinture,
                          @RequestParam(value = "retour", required = false) String retour,
                          RedirectAttributes redirect) {

        // Un refus revient sur la fiche, en rouge, et non sur la page d'erreur
        // generale : celle-ci n'offre qu'un retour a l'accueil, et la saisie
        // serait perdue. Meme traitement que la fiche moniteur — le grade
        // s'ecrit des deux cotes, il doit echouer pareil des deux cotes.
        try {
            Student student = studentService.setBelt(id, categorie(categorie), Belt.parse(ceinture),
                    currentUser.requireMonitor());
            redirect.addFlashAttribute("info", student.hasBelt()
                    ? "Grade enregistre : " + student.getBeltLabel() + "."
                    : "Grade retire de la fiche.");
        } catch (org.springframework.web.server.ResponseStatusException e) {
            redirect.addFlashAttribute("error", e.getReason() == null
                    ? "Le grade n'a pas pu etre enregistre." : e.getReason());
        }
        return "redirect:" + interne(retour, "/eleves/" + id);
    }

    private BeltCategory categorie(String nom) {
        if (nom == null || nom.isBlank()) {
            return null;
        }
        try {
            return BeltCategory.valueOf(nom.trim());
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    /** N'accepte qu'une redirection interne : le parametre vient de la page. */
    private String interne(String retour, String defaut) {
        return Redirections.interneOu(retour, defaut);
    }

    private String enregistrerPhoto(Student student, MultipartFile photo) {
        if (photo == null || photo.isEmpty()) {
            return null;
        }
        try {
            photoService.store(student, photo);
            return null;
        } catch (ProfilePhotoService.InvalidPhotoException ex) {
            return "La fiche est enregistree, mais la photo a ete refusee : " + ex.getMessage();
        }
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

    /** L'inverse exact du retrait, avec la meme garde. */
    @PostMapping("/{id}/reactiver")
    public String reactivate(@PathVariable Long id, RedirectAttributes redirect) {
        guard.requireStudentAccess(id);
        Student student = studentService.require(id);
        Long groupId = student.getGroup().getId();
        guard.requireOwnGroup(groupId);
        try {
            studentService.reactivate(id);
            journal.recordOwn(currentUser.requireMonitor(),
                    "Vous avez remis " + student.getFullName() + " dans le groupe.");
            redirect.addFlashAttribute("info", student.getFullName()
                    + " fait de nouveau partie du groupe, avec tout son historique.");
        } catch (org.springframework.web.server.ResponseStatusException e) {
            redirect.addFlashAttribute("error", e.getReason());
        }
        return "redirect:/eleves?groupe=" + groupId;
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
