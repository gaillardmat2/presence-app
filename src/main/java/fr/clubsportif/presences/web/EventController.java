package fr.clubsportif.presences.web;

import fr.clubsportif.presences.domain.ClubEvent;
import fr.clubsportif.presences.security.CurrentUser;
import fr.clubsportif.presences.service.ClubEventService;
import fr.clubsportif.presences.service.ClubService;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/**
 * Les stages, cote moniteur : tenir la feuille d'un stage deja cree.
 *
 * <p>La creation, le prix et le report au livre vivent dans l'administration.
 * Ici, tout moniteur du club coche les presents, encaisse et ajoute quelqu'un
 * qui se presente le jour meme — c'est celui qui est sur le tapis qui fait
 * l'appel.</p>
 */
@Controller
@RequestMapping("/stages")
public class EventController {

    private final ClubEventService stages;
    private final ClubService clubService;
    private final CurrentUser currentUser;

    public EventController(ClubEventService stages, ClubService clubService, CurrentUser currentUser) {
        this.stages = stages;
        this.clubService = clubService;
        this.currentUser = currentUser;
    }

    @GetMapping
    public String liste(Model model) {
        model.addAttribute("stages", stages.lesMiens());
        return "stages/liste";
    }

    @GetMapping("/{id}")
    public String feuille(@PathVariable Long id, Model model) {
        ClubEvent stage = stages.require(id);
        stages.exigerAccesTenue(stage);
        model.addAttribute("stage", stage);
        model.addAttribute("groupes", clubService.groupsOf(stage.getClub()));
        model.addAttribute("encaisse", stages.encaisseCents(stage));
        model.addAttribute("peutGerer", peutGerer(stage));
        return "stages/feuille";
    }

    @PostMapping("/{id}/groupe")
    public String ajouterGroupe(@PathVariable Long id,
                                @RequestParam("groupe") Long groupId,
                                RedirectAttributes redirect) {
        try {
            int ajoutes = stages.ajouterGroupe(id, groupId);
            redirect.addFlashAttribute("info", ajoutes == 0
                    ? "Tous les élèves de ce groupe étaient déjà inscrits."
                    : ajoutes + " élève(s) ajouté(s).");
        } catch (ResponseStatusException e) {
            redirect.addFlashAttribute("error", e.getReason());
        }
        return "redirect:/stages/" + id;
    }

    @PostMapping("/{id}/exterieur")
    public String ajouterExterieur(@PathVariable Long id,
                                   @RequestParam("nom") String nom,
                                   RedirectAttributes redirect) {
        try {
            stages.ajouterExterieur(id, nom);
            redirect.addFlashAttribute("info", "Participant ajouté.");
        } catch (ResponseStatusException e) {
            redirect.addFlashAttribute("error", e.getReason());
        }
        return "redirect:/stages/" + id;
    }

    @PostMapping("/{id}/participants/{participant}/presence")
    public String presence(@PathVariable Long id,
                           @PathVariable("participant") Long participantId,
                           @RequestParam("present") boolean present) {
        stages.presence(participantId, present);
        return "redirect:/stages/" + id;
    }

    @PostMapping("/{id}/participants/{participant}/paiement")
    public String paiement(@PathVariable Long id,
                           @PathVariable("participant") Long participantId,
                           @RequestParam("paye") boolean paye) {
        stages.paiement(participantId, paye);
        return "redirect:/stages/" + id;
    }

    @PostMapping("/{id}/participants/{participant}/montant")
    public String montant(@PathVariable Long id,
                          @PathVariable("participant") Long participantId,
                          @RequestParam(value = "montant", required = false) String montant,
                          RedirectAttributes redirect) {
        try {
            Long centimes = montant == null || montant.isBlank()
                    ? null
                    : fr.clubsportif.presences.domain.Montants.centimes(montant);
            stages.montant(participantId, centimes);
            redirect.addFlashAttribute("info", centimes == null
                    ? "Montant remis au tarif du stage."
                    : "Montant enregistré.");
        } catch (IllegalArgumentException | ResponseStatusException e) {
            redirect.addFlashAttribute("error", "Montant invalide.");
        }
        return "redirect:/stages/" + id;
    }

    @PostMapping("/{id}/participants/{participant}/retirer")
    public String retirer(@PathVariable Long id,
                          @PathVariable("participant") Long participantId,
                          RedirectAttributes redirect) {
        stages.retirer(participantId);
        redirect.addFlashAttribute("info", "Participant retiré du stage.");
        return "redirect:/stages/" + id;
    }

    /** Le lien vers l'administration n'est propose qu'a qui peut s'en servir. */
    private boolean peutGerer(ClubEvent stage) {
        return currentUser.requirePrincipal().isAdminIn(stage.getClub().getId());
    }
}
