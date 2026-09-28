package fr.clubsportif.presences.web.admin;

import fr.clubsportif.presences.domain.Belt;
import fr.clubsportif.presences.domain.BeltCategory;
import fr.clubsportif.presences.domain.Club;
import fr.clubsportif.presences.domain.Role;
import fr.clubsportif.presences.domain.Student;
import fr.clubsportif.presences.repository.StudentRepository;
import fr.clubsportif.presences.security.AccessGuard;
import fr.clubsportif.presences.security.CurrentUser;
import fr.clubsportif.presences.service.ProfilePhotoService;
import fr.clubsportif.presences.service.ClubService;
import fr.clubsportif.presences.service.PersonService;
import fr.clubsportif.presences.service.MonitorService;
import fr.clubsportif.presences.service.StudentService;
import fr.clubsportif.presences.web.form.MonitorForm;
import fr.clubsportif.presences.web.form.StudentForm;
import jakarta.validation.Valid;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.util.ArrayList;
import java.util.List;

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
    private final AccessGuard guard;

    private final ProfilePhotoService photoService;
    private final PersonService personService;
    private final fr.clubsportif.presences.service.CotisationService cotisationService;
    private final fr.clubsportif.presences.service.StudentExportService exportService;

    public AdminPeopleController(MonitorService monitorService,
                                 StudentService studentService,
                                 ClubService clubService,
                                 StudentRepository studentRepository,
                                 AdminSupport support,
                                 CurrentUser currentUser,
                                 AccessGuard guard,
                                 ProfilePhotoService photoService,
                                 PersonService personService,
                                 fr.clubsportif.presences.service.CotisationService cotisationService,
                                 fr.clubsportif.presences.service.StudentExportService exportService) {
        this.monitorService = monitorService;
        this.studentService = studentService;
        this.clubService = clubService;
        this.studentRepository = studentRepository;
        this.support = support;
        this.currentUser = currentUser;
        this.guard = guard;
        this.photoService = photoService;
        this.personService = personService;
        this.cotisationService = cotisationService;
        this.exportService = exportService;
    }

    // -------------------------------------------------- export des eleves

    /**
     * La liste des eleves, en classeur : un groupe, ou tout le club.
     *
     * <p>Sans parametre {@code groupe}, le fichier reprend TOUS les groupes du
     * club, un onglet chacun, precede d'un recapitulatif. Le club vient de
     * {@code support.prepare}, qui verifie deja l'acces ; un groupe demande est
     * verifie en plus, sans quoi « mon club + le groupe du voisin » sortirait
     * les coordonnees des familles d'un autre club.</p>
     */
    @GetMapping("/eleves/export.xlsx")
    public org.springframework.http.ResponseEntity<byte[]> exportStudents(
            @RequestParam(value = "club", required = false) Long clubId,
            @RequestParam(value = "groupe", required = false) Long groupId,
            @RequestParam(value = "saison", required = false) Integer saison,
            Model model) {
        Club club = support.resolveClub(clubId);
        int annee = cotisationService.saison(saison);
        var blocs = blocs(club, groupId, annee);
        String quoi = groupId == null ? club.getName() : clubService.requireGroup(groupId).getName();
        return org.springframework.http.ResponseEntity.ok()
                .contentType(org.springframework.http.MediaType.parseMediaType(
                        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .header("Content-Disposition", "attachment; filename=\""
                        + exportService.nomDeFichier(quoi, annee) + "\"")
                .body(exportService.classeur(club, blocs, annee));
    }

    /** La meme liste, mise en page pour le papier. */
    @GetMapping("/eleves/impression")
    public String printStudents(@RequestParam(value = "club", required = false) Long clubId,
                                @RequestParam(value = "groupe", required = false) Long groupId,
                                @RequestParam(value = "saison", required = false) Integer saison,
                                Model model) {
        Club club = support.resolveClub(clubId);
        int annee = cotisationService.saison(saison);
        model.addAttribute("club", club);
        model.addAttribute("blocs", blocs(club, groupId, annee));
        model.addAttribute("saisonLibelle", fr.clubsportif.presences.domain.Season.label(annee));
        model.addAttribute("retour", "/admin/eleves?club=" + club.getId()
                + (groupId == null ? "" : "&groupe=" + groupId));
        return "eleves/impression";
    }

    private java.util.List<fr.clubsportif.presences.service.StudentExportService.Bloc> blocs(
            Club club, Long groupId, int saison) {
        if (groupId != null) {
            guard.requireGroupAccess(groupId);
            var groupe = clubService.requireGroup(groupId);
            if (!groupe.getClub().getId().equals(club.getId())) {
                throw new ResponseStatusException(org.springframework.http.HttpStatus.FORBIDDEN,
                        "Ce groupe n'appartient pas a ce club");
            }
            return java.util.List.of(exportService.bloc(groupe, saison));
        }
        return exportService.blocs(clubService.groupsOf(club), saison);
    }

    // ------------------------------------------------------------ moniteurs

    @GetMapping("/moniteurs")
    public String monitors(@RequestParam(value = "club", required = false) Long clubId, Model model) {
        Club club = support.prepare(model, clubId);
        // Les appartenances, et non les moniteurs : role et groupe n'ont de sens
        // que rapportes au club administre.
        model.addAttribute("memberships", monitorService.membershipsOfClub(club));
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
        model.addAttribute("autresGroupes", java.util.List.of());
        gradeDuMoniteur(model);
        return "admin/moniteur-formulaire";
    }

    /**
     * Fiche d'un moniteur, vue depuis un club. Le formulaire porte sur son
     * appartenance a ce club-la ; ses autres clubs sont listes a cote, car un
     * meme moniteur peut encadrer ailleurs avec un autre role.
     */
    @GetMapping("/moniteurs/{id}")
    public String editMonitor(@PathVariable Long id,
                              @RequestParam(value = "club", required = false) Long clubId,
                              Model model) {
        // Le compte est garde avant toute lecture : sans cela, « ?club=le mien »
        // suffisait a ouvrir la fiche de n'importe quel moniteur de
        // l'organisation, avec son e-mail et la liste de ses clubs.
        var monitor = monitorService.requireManageable(id);
        Long cible = clubId != null ? clubId
                : (monitor.getMemberships().isEmpty() ? null : monitor.getMemberships().get(0).getClubId());
        Club club = support.prepare(model, cible);
        model.addAttribute("monitorForm", MonitorForm.of(monitor, club));
        model.addAttribute("monitor", monitor);
        model.addAttribute("groups", clubService.groupsOf(club));
        model.addAttribute("roles", availableRoles());
        model.addAttribute("memberships", monitor.getMemberships());
        model.addAttribute("joinableClubs", joinableClubs(monitor));
        // La meme personne peut suivre les cours ailleurs : le dire ici evite de
        // recreer une fiche eleve en double sans le savoir.
        model.addAttribute("elevesLies", personService.studentsOf(monitor));
        model.addAttribute("autresGroupes", autresGroupes(monitor, club));
        gradeDuMoniteur(model);
        return "admin/moniteur-formulaire";
    }

    /**
     * Les autres groupes encadres dans ce club, par leur nom.
     *
     * <p>Le champ « Groupe » ne porte que le rattachement ; sans cette ligne,
     * la fiche d'un moniteur qui tient le dimanche et le mardi n'en montrerait
     * qu'un, et on le croirait retire de l'autre.</p>
     */
    private List<String> autresGroupes(fr.clubsportif.presences.domain.Monitor monitor, Club club) {
        var membership = monitor.membershipIn(club == null ? null : club.getId());
        if (membership == null) {
            return List.of();
        }
        List<String> noms = new ArrayList<>();
        for (var groupe : membership.getExtraGroups()) {
            noms.add(groupe.getName());
        }
        return noms;
    }

    /**
     * Les listes de la carte du grade, sur la fiche moniteur.
     *
     * <p>Ecrites une fois : elles etaient posees a l'ouverture de la fiche et
     * oubliees au retour d'une saisie fautive, ou la meme carte s'affiche. Deux
     * chemins vers un ecran, deux modeles differents — c'est la faute qui laisse
     * un composant vide sans que rien n'echoue.</p>
     */
    private void gradeDuMoniteur(Model model) {
        model.addAttribute("beltCategories", BeltCategory.values());
        model.addAttribute("beltsEnfant", Belt.of(BeltCategory.ENFANT));
        model.addAttribute("beltsAdulte", Belt.of(BeltCategory.ADULTE));
    }

    /** Rattachement du moniteur a un club supplementaire. */
    @PostMapping("/moniteurs/{id}/clubs")
    public String addMembership(@PathVariable Long id,
                                @RequestParam("clubId") Long clubId,
                                @RequestParam(value = "role", required = false) Role role,
                                @RequestParam(value = "groupId", required = false) Long groupId,
                                RedirectAttributes redirect) {
        monitorService.addMembership(id, clubId, role, groupId);
        redirect.addFlashAttribute("info", "Moniteur rattache au club.");
        return "redirect:/admin/moniteurs/" + id + "?club=" + clubId;
    }

    @PostMapping("/moniteurs/{id}/clubs/{clubId}/retirer")
    public String removeMembership(@PathVariable Long id,
                                   @PathVariable Long clubId,
                                   RedirectAttributes redirect) {
        monitorService.removeMembership(id, clubId);
        redirect.addFlashAttribute("info", "Moniteur retire du club.");
        return "redirect:/admin/moniteurs/" + id;
    }

    /** Clubs ou le moniteur n'est pas encore, et que l'on a le droit d'ouvrir. */
    private List<Club> joinableClubs(fr.clubsportif.presences.domain.Monitor monitor) {
        List<Club> ouverts = new ArrayList<>();
        for (Club club : clubService.allClubs()) {
            if (!monitor.belongsTo(club.getId()) && guard.canAccessClub(club.getId())) {
                ouverts.add(club);
            }
        }
        return ouverts;
    }

    @PostMapping("/moniteurs")
    public String saveMonitor(@Valid @ModelAttribute("monitorForm") MonitorForm form,
                              BindingResult binding,
                              Model model,
                              RedirectAttributes redirect) {
        if (binding.hasErrors()) {
            return formulaireMoniteur(model, form);
        }
        return enregistrerMoniteur(model, form, redirect);
    }

    /**
     * Reaffiche la fiche moniteur avec tout ce qu'elle attend.
     *
     * <p>Les deux retours d'erreur passent par ici — la saisie refusee par la
     * validation, et celle refusee par le metier. Ils recopiaient chacun leur
     * liste a la main, et l'un d'eux en avait oublie trois : la carte « Ses
     * clubs » s'ouvrait sans « memberships », et la page tombait en cours
     * d'ecriture. Un ecran ne depend pas de la porte par laquelle on y
     * arrive.</p>
     */
    private String formulaireMoniteur(Model model, MonitorForm form) {
        Club club = support.prepare(model, form.getClubId());
        model.addAttribute("groups", clubService.groupsOf(club));
        model.addAttribute("roles", availableRoles());
        model.addAttribute("autresGroupes", java.util.List.of());
        gradeDuMoniteur(model);
        if (form.getId() != null) {
            // La carte du grade s'affiche des que « monitor » est pose : il lui
            // faut donc aussi ses listes. Sans elles, le retour d'une saisie
            // fautive rendait deux listes deroulantes vides — la fiche
            // paraissait cassee alors qu'elle signalait une erreur de
            // formulaire.
            var existant = monitorService.requireManageable(form.getId());
            model.addAttribute("monitor", existant);
            model.addAttribute("autresGroupes", autresGroupes(existant, club));
            // La carte « Ses clubs » s'ouvre des que « monitor » est pose, et
            // lit « memberships » dans une operation : sans ces lignes, une
            // adresse e-mail mal tapee faisait tomber la page en cours
            // d'ecriture — le bloc d'erreur s'affichait a la place de la carte,
            // avec le code 200 deja envoye.
            model.addAttribute("memberships", existant.getMemberships());
            model.addAttribute("joinableClubs", joinableClubs(existant));
            model.addAttribute("elevesLies", personService.studentsOf(existant));
        }
        return "admin/moniteur-formulaire";
    }

    /**
     * Enregistre, et rend la main a la fiche quand le metier refuse.
     *
     * <p>Deux refus ordinaires sortaient sur la page d'erreur generale, dont la
     * seule issue est « retour a l'accueil » : l'adresse e-mail deja prise, et
     * le jour reserve aux ceintures noires. Tout le formulaire etait perdu —
     * identite, telephone, role, jours, ceinture — pour une regle que l'ecran
     * savait pourtant enoncer. Le refus revient donc en rouge sur la fiche,
     * comme celui du grade.</p>
     */
    private String enregistrerMoniteur(Model model, MonitorForm form, RedirectAttributes redirect) {
        Club club = clubService.requireClub(form.getClubId());
        fr.clubsportif.presences.domain.Monitor monitor;
        try {
            monitor = form.getId() == null
                    ? monitorService.create(form, currentUser.requireMonitor())
                    : monitorService.update(form.getId(), form);
        } catch (ResponseStatusException e) {
            model.addAttribute("error", e.getReason() == null
                    ? "Le moniteur n'a pas pu etre enregistre." : e.getReason());
            return formulaireMoniteur(model, form);
        }

        redirect.addFlashAttribute("info", form.getId() != null
                ? "Moniteur mis a jour."
                : (form.isSendInvitation()
                        ? "Moniteur cree. Un lien d'inscription a ete envoye a " + monitor.getEmail() + "."
                        : "Moniteur cree. Pensez a lui envoyer son lien d'inscription."));

        // Le grade manquant n'empeche pas d'enregistrer : il se signale. Bloquer
        // tant que les grades ne sont pas saisis aurait exige une derogation
        // pour des ceintures noires, ce qui aurait vide la derogation de son
        // sens avant meme qu'elle serve.
        String avertissement = monitorService.avertissementGrade(monitor, club);
        if (avertissement != null) {
            redirect.addFlashAttribute("error", avertissement);
        }
        // On reste sur la fiche moniteur (cree ou mise a jour), pas sur la liste.
        return "redirect:/admin/moniteurs/" + monitor.getId()
                + (club.getId() == null ? "" : "?club=" + club.getId());
    }

    /**
     * Le grade d'un moniteur. Il porte sur la personne : s'il est aussi inscrit
     * comme eleve, la meme ceinture apparait sur sa fiche eleve.
     *
     * <h2>Un refus revient sur la fiche, pas sur une page d'erreur</h2>
     * Il n'y revenait pas : le moindre refus rendait la page d'erreur generale,
     * qui n'offre qu'un bouton « retour a l'accueil ». On perdait la fiche, et
     * la saisie avec — pour deux listes deroulantes. Or c'est la seule porte ou
     * se saisit le grade d'un moniteur, et le grade commande la regle des jours
     * reserves : rester coince ici bloque le rattachement d'un moniteur a un
     * jour. Le refus s'affiche donc en rouge <em>sur la fiche</em>, comme
     * partout ailleurs dans l'application.
     */
    @PostMapping("/moniteurs/{id}/grade")
    public String setMonitorBelt(@PathVariable Long id,
                                 @RequestParam(value = "beltCategory", required = false) String categorie,
                                 @RequestParam(value = "belt", required = false) String ceinture,
                                 @RequestParam(value = "club", required = false) Long clubId,
                                 RedirectAttributes redirect) {

        String retour = "redirect:/admin/moniteurs/" + id + (clubId == null ? "" : "?club=" + clubId);
        try {
            var monitor = monitorService.setBelt(id, categorieDeGrade(categorie),
                    Belt.parse(ceinture), currentUser.requireMonitor());
            redirect.addFlashAttribute("info", monitor.hasBelt()
                    ? "Grade enregistre : " + monitor.getBeltLabel() + "."
                    : "Grade retire de la fiche.");
        } catch (ResponseStatusException e) {
            redirect.addFlashAttribute("error", e.getReason() == null
                    ? "Le grade n'a pas pu etre enregistre." : e.getReason());
        }
        return retour;
    }

    private BeltCategory categorieDeGrade(String nom) {
        if (nom == null || nom.isBlank()) {
            return null;
        }
        try {
            return BeltCategory.valueOf(nom.trim());
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    @PostMapping("/moniteurs/{id}/invitation")
    public String resendInvitation(@PathVariable Long id,
                                   @RequestParam(value = "club", required = false) Long clubId,
                                   RedirectAttributes redirect) {
        monitorService.resendInvitation(id, currentUser.requireMonitor());
        redirect.addFlashAttribute("info", "Lien d'inscription renvoye.");
        return "redirect:/admin/moniteurs/" + id + (clubId == null ? "" : "?club=" + clubId);
    }

    @PostMapping("/moniteurs/{id}/actif")
    public String toggleMonitor(@PathVariable Long id,
                                @RequestParam("actif") boolean enabled,
                                @RequestParam(value = "club", required = false) Long clubId,
                                jakarta.servlet.http.HttpServletRequest request,
                                RedirectAttributes redirect) {
        monitorService.setEnabled(id, enabled);
        redirect.addFlashAttribute("info", enabled ? "Compte reactive." : "Compte desactive.");
        return fr.clubsportif.presences.web.Redirections.apresEnregistrement(request,
                "/admin/moniteurs/" + id + (clubId == null ? "" : "?club=" + clubId));
    }

    @PostMapping("/moniteurs/{id}/supprimer")
    public String deleteMonitor(@PathVariable Long id, RedirectAttributes redirect) {
        // Le refus revient sur la liste, en rouge, et non sur la page d'erreur
        // generale : c'est exactement ce qu'on voyait en tentant de supprimer
        // un moniteur ou un eleve, et l'ecran n'offrait alors qu'un retour a
        // l'accueil.
        try {
            MonitorService.Resultat resultat = monitorService.delete(id);
            redirect.addFlashAttribute("info", resultat == MonitorService.Resultat.ARCHIVE
                    ? "Moniteur supprime. Son registre de presence et ses prestations sont conserves "
                            + "pour la paie et les conventions."
                    : "Moniteur supprime.");
        } catch (ResponseStatusException e) {
            redirect.addFlashAttribute("error", e.getReason());
        }
        return "redirect:/admin/moniteurs";
    }

    // --------------------------------------------------------------- eleves

    @GetMapping("/eleves")
    public String students(@RequestParam(value = "club", required = false) Long clubId,
                           @RequestParam(value = "groupe", required = false) Long groupId,
                           Model model) {
        Club club = support.prepare(model, clubId);
        // Le club etait verifie, le groupe ne l'etait pas : « ?club=le mien
        // &groupe=42 » affichait les eleves d'un autre club, coordonnees du
        // responsable legal comprises. Le filtre doit etre garde comme le reste.
        if (groupId != null) {
            guard.requireGroupAccess(groupId);
        }
        model.addAttribute("groups", clubService.groupsOf(club));
        model.addAttribute("selectedGroupId", groupId);
        model.addAttribute("students", groupId == null
                ? studentRepository.findByClubId(club.getId())
                : studentRepository.findByGroupIdOrderByLastNameAscFirstNameAsc(groupId));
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
        // Les listes du bloc « ceinture a l'inscription ». La carte « Grade »,
        // elle, ne s'affiche pas ici : l'eleve n'existe pas encore.
        model.addAttribute("beltCategories", BeltCategory.values());
        model.addAttribute("beltsEnfant", Belt.of(BeltCategory.ENFANT));
        model.addAttribute("beltsAdulte", Belt.of(BeltCategory.ADULTE));
        return "admin/eleve-formulaire";
    }

    @GetMapping("/eleves/{id}")
    public String editStudent(@PathVariable Long id, Model model) {
        Student student = studentService.require(id);
        Club club = support.prepare(model, student.getGroup().getClub().getId());
        model.addAttribute("studentForm", StudentForm.of(student));
        model.addAttribute("student", student);
        model.addAttribute("groups", clubService.groupsOf(club));
        identitePartagee(model, student);
        grade(model, student);
        // La saison courante, et la suivante des juin : certains paient la
        // prochaine avant la fin de celle-ci.
        model.addAttribute("cotisations", cotisationService.statutsDe(student));
        return "admin/eleve-formulaire";
    }

    /**
     * De quoi dire, sur la fiche, que cette personne a aussi un compte moniteur
     * — ou qu'un compte lui ressemble beaucoup.
     */
    private void identitePartagee(Model model, Student student) {
        model.addAttribute("monitorLie", personService.monitorOf(student));
        model.addAttribute("candidatsIdentite", personService.candidats(student));
    }

    /**
     * La carte du grade, identique a celle des ecrans moniteur. Les listes
     * viennent du controleur : un acces a une classe statique depuis un gabarit
     * a deja coute une erreur 500 sur la fiche club.
     */
    private void grade(Model model, Student student) {
        model.addAttribute("beltCategories", BeltCategory.values());
        model.addAttribute("beltsEnfant", Belt.of(BeltCategory.ENFANT));
        model.addAttribute("beltsAdulte", Belt.of(BeltCategory.ADULTE));
        model.addAttribute("historiqueGrades", studentService.beltHistory(student));
        model.addAttribute("peutModifierGrade", guard.canEditBelt(student.getGroup().getId()));
        model.addAttribute("retourGrade", "/admin/eleves/" + student.getId());
    }

    /** Declare que cette fiche eleve et ce compte moniteur sont la meme personne. */
    @PostMapping("/eleves/{id}/lier")
    public String lierIdentite(@PathVariable Long id,
                               @RequestParam("monitorId") Long monitorId,
                               RedirectAttributes redirect) {
        personService.lier(id, monitorId);
        redirect.addFlashAttribute("info",
                "Les deux fiches designent desormais la meme personne. "
                        + "L'identite suivie est celle du compte moniteur.");
        return "redirect:/admin/eleves/" + id;
    }

    @PostMapping("/eleves/{id}/delier")
    public String delierIdentite(@PathVariable Long id, RedirectAttributes redirect) {
        personService.delier(id);
        redirect.addFlashAttribute("info",
                "Fiche detachee du compte moniteur : elle redevient une personne distincte.");
        return "redirect:/admin/eleves/" + id;
    }

    @PostMapping("/eleves")
    public String saveStudent(@Valid @ModelAttribute("studentForm") StudentForm form,
                              BindingResult binding,
                              @RequestParam(value = "photo", required = false) MultipartFile photo,
                              Model model,
                              RedirectAttributes redirect) {
        if (form.getGroupId() == null) {
            binding.rejectValue("groupId", "required", "Le groupe est obligatoire");
        }
        if (binding.hasErrors()) {
            // Le club du groupe choisi, et non le club affiche : sur une fiche
            // ouverte dans le second club d'un gerant, reafficher le premier
            // aurait propose les mauvais groupes et les mauvais jours.
            Club club = support.prepare(model, clubDuGroupe(form.getGroupId()));
            model.addAttribute("groups", clubService.groupsOf(club));
            model.addAttribute("beltCategories", BeltCategory.values());
            model.addAttribute("beltsEnfant", Belt.of(BeltCategory.ENFANT));
            model.addAttribute("beltsAdulte", Belt.of(BeltCategory.ADULTE));
            if (form.getId() != null) {
                // « student » commande l'affichage de la carte du grade : pose,
                // il faut aussi ce dont elle vit. Absent, la carte ne s'affiche
                // pas — ce qui est juste sur une creation.
                Student existant = studentService.require(form.getId());
                // La garde porte sur le club de L'ELEVE CHARGE, et non sur celui
                // du formulaire. Sans elle, poster un identifiant d'eleve d'un
                // autre club avec un prenom vide suffisait a faire echouer la
                // validation, et la page revenait en 200 avec la fiche de cet
                // enfant-la : nom, grade, et tout l'historique de ses passages.
                // Une garde posee sur une valeur que l'attaquant fournit ne
                // garde rien.
                guard.requireClubAccess(existant.getGroup().getClub().getId());
                model.addAttribute("student", existant);
                identitePartagee(model, existant);
                grade(model, existant);
            }
            return "admin/eleve-formulaire";
        }
        Student student;
        if (form.getId() == null) {
            student = studentService.create(form, currentUser.requireMonitor());
            redirect.addFlashAttribute("info", "Eleve ajoute.");
            // La ceinture d'arrivee, si elle a ete saisie. Ecrite apres la
            // creation et par le meme chemin que partout ailleurs : elle vit sur
            // la personne, et le passage entre donc dans l'historique des
            // grades des la premiere ligne.
            Belt arrivee = Belt.parse(form.getBelt());
            if (arrivee != null) {
                student = studentService.setBelt(student.getId(), arrivee.getCategory(),
                        arrivee, currentUser.requireMonitor());
                redirect.addFlashAttribute("info",
                        "Eleve ajoute, avec la " + arrivee.getLabel().toLowerCase() + ".");
            }
        } else {
            student = studentService.update(form.getId(), form);
            redirect.addFlashAttribute("info", "Eleve mis a jour.");
        }

        // Une photo refusee n'annule pas l'enregistrement de la fiche, deja
        // faite : on garde la fiche et on dit ce qui n'est pas passe.
        if (photo != null && !photo.isEmpty()) {
            try {
                photoService.store(student, photo);
            } catch (ProfilePhotoService.InvalidPhotoException ex) {
                redirect.addFlashAttribute("error",
                        "La fiche est enregistree, mais la photo a ete refusee : " + ex.getMessage());
            }
        }
        // On revient sur la fiche de l'eleve (cree ou mis a jour), pas la liste.
        return "redirect:/admin/eleves/" + student.getId();
    }

    @PostMapping("/eleves/{id}/supprimer")
    public String deleteStudent(@PathVariable Long id, RedirectAttributes redirect) {
        try {
            studentService.delete(id);
            redirect.addFlashAttribute("info", "Eleve supprime, avec son registre de presence.");
        } catch (ResponseStatusException e) {
            redirect.addFlashAttribute("error", e.getReason());
        }
        return "redirect:/admin/eleves";
    }

    @PostMapping("/eleves/{id}/desactiver")
    public String deactivateStudent(@PathVariable Long id,
                                    jakarta.servlet.http.HttpServletRequest request,
                                    RedirectAttributes redirect) {
        studentService.deactivate(id);
        redirect.addFlashAttribute("info",
                "Eleve desactive : son historique est conserve, et « Reactiver » le remet tel quel.");
        return fr.clubsportif.presences.web.Redirections.apresEnregistrement(request,
                "/admin/eleves?club=" + clubDeLEleve(id));
    }

    @PostMapping("/eleves/{id}/reactiver")
    public String reactivateStudent(@PathVariable Long id,
                                    jakarta.servlet.http.HttpServletRequest request,
                                    RedirectAttributes redirect) {
        try {
            Student student = studentService.reactivate(id);
            redirect.addFlashAttribute("info", student.getFullName()
                    + " est reactive, avec son registre, ses grades et ses coordonnees.");
        } catch (ResponseStatusException e) {
            redirect.addFlashAttribute("error", e.getReason());
        }
        return fr.clubsportif.presences.web.Redirections.apresEnregistrement(request,
                "/admin/eleves?club=" + clubDeLEleve(id));
    }

    /** Revenir sur le club de l'eleve, et non sur le premier club de la liste. */
    private Long clubDeLEleve(Long id) {
        return studentService.require(id).getGroup().getClub().getId();
    }

    /** Le club du groupe, pour reouvrir un formulaire sur le bon club. */
    private Long clubDuGroupe(Long groupId) {
        if (groupId == null) {
            return null;
        }
        try {
            return clubService.requireGroup(groupId).getClub().getId();
        } catch (RuntimeException e) {
            return null;
        }
    }

    /** Un administrateur de club ne peut pas creer de sysadmin. */
    /**
     * Roles proposes pour une appartenance. SYSADMIN n'en fait pas partie : il ne
     * porte pas sur un club, et s'accorde depuis l'ecran des administrateurs.
     */
    private List<Role> availableRoles() {
        return List.of(Role.MONITOR, Role.CLUB_ADMIN);
    }
}
