package fr.clubsportif.presences.web;

import fr.clubsportif.presences.domain.Monitor;
import fr.clubsportif.presences.domain.TrainingGroup;
import fr.clubsportif.presences.domain.MonitorPhoto;
import fr.clubsportif.presences.repository.MonitorRepository;
import fr.clubsportif.presences.security.CurrentUser;
import fr.clubsportif.presences.service.AccountJournal;
import fr.clubsportif.presences.service.ClubService;
import fr.clubsportif.presences.service.MonitorService;
import fr.clubsportif.presences.service.ProfilePhotoService;
import fr.clubsportif.presences.web.form.ProfileForm;
import jakarta.validation.Valid;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.time.Duration;
import java.util.Optional;

/**
 * Ecran « Mon profil » : un moniteur y modifie ses propres coordonnees et depose
 * sa photo. Un administrateur passe, lui, par l'interface d'administration pour
 * agir sur les autres comptes.
 */
@Controller
public class ProfileController {

    private final CurrentUser currentUser;
    private final MonitorRepository monitorRepository;
    private final ProfilePhotoService photoService;
    private final AccountJournal journal;
    private final MonitorService monitorService;
    private final ClubService clubService;

    public ProfileController(CurrentUser currentUser,
                             MonitorRepository monitorRepository,
                             ProfilePhotoService photoService,
                             AccountJournal journal,
                             MonitorService monitorService,
                             ClubService clubService) {
        this.currentUser = currentUser;
        this.monitorRepository = monitorRepository;
        this.photoService = photoService;
        this.journal = journal;
        this.monitorService = monitorService;
        this.clubService = clubService;
    }

    @GetMapping("/mon-profil")
    public String form(Model model) {
        Monitor monitor = currentUser.requireMonitor();
        if (!model.containsAttribute("profileForm")) {
            model.addAttribute("profileForm", toForm(monitor));
        }
        model.addAttribute("monitor", monitor);
        model.addAttribute("events", journal.recent(monitor));
        model.addAttribute("cibles", monitorService.selfTargets(monitor));
        return "mon-profil";
    }

    /**
     * Auto-rattachement, reserve aux administrateurs. La valeur recue designe
     * soit un club sans groupe, soit un groupe — un seul menu deroulant plutot
     * que deux listes liees, qui auraient demande du JavaScript pour se filtrer
     * l'une l'autre.
     */
    @PostMapping("/mon-profil/rattachement")
    public String selfAssign(@RequestParam("cible") String cible, RedirectAttributes redirect) {
        Monitor monitor = currentUser.requireMonitor();

        if (cible == null || cible.isBlank()) {
            redirect.addFlashAttribute("error", "Aucun rattachement choisi.");
            return "redirect:/mon-profil";
        }

        String[] parts = cible.split(":", 2);
        Long identifiant;
        try {
            identifiant = Long.valueOf(parts[1]);
        } catch (RuntimeException e) {
            redirect.addFlashAttribute("error", "Rattachement illisible.");
            return "redirect:/mon-profil";
        }

        if ("club".equals(parts[0])) {
            monitorService.selfAssign(monitor, identifiant, null);
            redirect.addFlashAttribute("info",
                    "Vous etes rattache a ce club, sans groupe.");
        } else {
            TrainingGroup groupe = clubService.requireGroup(identifiant);
            monitorService.selfAssign(monitor, groupe.getClub().getId(), groupe.getId());
            redirect.addFlashAttribute("info",
                    "Vous encadrez maintenant le groupe " + groupe.getName() + ".");
        }
        return "redirect:/mon-profil";
    }

    @PostMapping("/mon-profil")
    @Transactional
    public String save(@Valid @ModelAttribute("profileForm") ProfileForm form,
                       BindingResult binding,
                       @RequestParam(value = "photo", required = false) MultipartFile photo,
                       Model model,
                       RedirectAttributes redirect) {

        Monitor monitor = currentUser.requireMonitor();

        String email = form.getEmail() == null ? "" : form.getEmail().trim().toLowerCase();
        if (!binding.hasFieldErrors("email")
                && !email.equalsIgnoreCase(monitor.getEmail())
                && monitorRepository.existsByEmailIgnoreCase(email)) {
            binding.rejectValue("email", "duplicate", "Cette adresse est deja utilisee par un autre compte.");
        }

        if (binding.hasErrors()) {
            model.addAttribute("monitor", monitor);
            model.addAttribute("events", journal.recent(monitor));
            // Sans cet attribut, la vue re-rendue sur erreur de saisie
            // planterait sur « cibles » : un gabarit ne recoit rien d'autre que
            // ce que la methode qui le rend y met.
            model.addAttribute("cibles", monitorService.selfTargets(monitor));
            return "mon-profil";
        }

        // L'IBAN est verifie AVANT de toucher a l'entite, et l'ordre est tout.
        // Ce moniteur est une entite managee : la moindre ecriture dessus part
        // en base au commit de la transaction, meme si l'on rend ensuite le
        // formulaire en erreur. Valider apres les setters enregistrait donc le
        // nom, le telephone et jusqu'a l'adresse e-mail — l'identifiant de
        // connexion — tout en affichant a l'utilisateur que rien n'avait ete
        // pris. Un enregistrement partiel silencieux, et le pire endroit pour
        // en avoir un.
        String compte;
        try {
            compte = fr.clubsportif.presences.domain.Iban.propre(form.getPayoutIban());
        } catch (IllegalArgumentException e) {
            binding.rejectValue("payoutIban", "format", e.getMessage());
            model.addAttribute("monitor", monitor);
            model.addAttribute("events", journal.recent(monitor));
            model.addAttribute("cibles", monitorService.selfTargets(monitor));
            return "mon-profil";
        }

        monitor.setFirstName(form.getFirstName().trim());
        monitor.setLastName(form.getLastName().trim());
        monitor.setEmail(email);
        monitor.setPhone(blankToNull(form.getPhone()));
        monitor.setPayoutIban(compte);
        monitorRepository.save(monitor);
        journal.recordOwn(monitor, "Vous avez modifie vos coordonnees.");

        if (photo != null && !photo.isEmpty()) {
            try {
                photoService.store(monitor, photo);
                journal.recordOwn(monitor, "Vous avez mis a jour votre photo de profil.");
            } catch (ProfilePhotoService.InvalidPhotoException ex) {
                // Les coordonnees sont enregistrees : seule la photo est rejetee.
                redirect.addFlashAttribute("error", ex.getMessage());
                return "redirect:/mon-profil";
            }
        }

        redirect.addFlashAttribute("info", "Votre profil est enregistre.");
        return "redirect:/mon-profil";
    }

    @PostMapping("/mon-profil/photo/supprimer")
    public String removePhoto(RedirectAttributes redirect) {
        Monitor monitor = currentUser.requireMonitor();
        if (monitor.hasPhoto()) {
            photoService.delete(monitor);
            journal.recordOwn(monitor, "Vous avez retire votre photo de profil.");
            redirect.addFlashAttribute("info", "Votre photo a ete retiree.");
        }
        return "redirect:/mon-profil";
    }

    /**
     * Sert la photo d'un moniteur. Accessible a toute personne connectee : les
     * moniteurs d'un meme club se cotoient sur le tapis, et l'URL ne revele rien
     * de plus qu'un visage deja visible en salle.
     *
     * L'URL porte un parametre de version ; la reponse peut donc etre mise en
     * cache longuement par le navigateur.
     */
    @GetMapping("/photos/moniteur/{id}")
    public ResponseEntity<byte[]> photo(@PathVariable Long id) {
        Optional<MonitorPhoto> photo = photoService.find(id);
        if (photo.isEmpty()) {
            return ResponseEntity.notFound().build();
        }
        MonitorPhoto found = photo.get();
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(found.getContentType()))
                .cacheControl(CacheControl.maxAge(Duration.ofDays(30)).cachePrivate())
                .body(found.getData());
    }

    private ProfileForm toForm(Monitor monitor) {
        ProfileForm form = new ProfileForm();
        form.setFirstName(monitor.getFirstName());
        form.setLastName(monitor.getLastName());
        form.setEmail(monitor.getEmail());
        form.setPhone(monitor.getPhone());
        form.setPayoutIban(monitor.getPayoutIban());
        return form;
    }

    private String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
