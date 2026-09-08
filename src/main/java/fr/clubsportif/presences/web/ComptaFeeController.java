package fr.clubsportif.presences.web;

import fr.clubsportif.presences.domain.BeltCategory;
import fr.clubsportif.presences.domain.CashEntry;
import fr.clubsportif.presences.domain.Club;
import fr.clubsportif.presences.domain.Mutuelles;
import fr.clubsportif.presences.domain.PaymentMethod;
import fr.clubsportif.presences.domain.Season;
import fr.clubsportif.presences.security.AccessGuard;
import fr.clubsportif.presences.security.CurrentUser;
import fr.clubsportif.presences.service.ClubService;
import fr.clubsportif.presences.service.FeeService;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * Les cotisations : l'etat d'une saison, et le rattachement des versements.
 *
 * <h2>Une saison, pas un exercice</h2>
 * Tous les ecrans de comptabilite raisonnent en annee civile ; celui-ci raisonne
 * en saison sportive, parce que c'est ainsi qu'une cotisation se doit. Le
 * selecteur du haut affiche donc « 2025-2026 » et non « 2025 » — la difference
 * doit se voir, sans quoi on croit avoir change d'exercice.
 */
@Controller
@RequestMapping("/compta/cotisations")
public class ComptaFeeController {

    private final FeeService cotisations;
    private final ClubService clubService;
    private final CurrentUser currentUser;
    private final AccessGuard guard;

    public ComptaFeeController(FeeService cotisations,
                               ClubService clubService,
                               CurrentUser currentUser,
                               AccessGuard guard) {
        this.cotisations = cotisations;
        this.clubService = clubService;
        this.currentUser = currentUser;
        this.guard = guard;
    }

    // ----------------------------------------------------------------- etat

    @GetMapping
    public String etat(@RequestParam(value = "club", required = false) Long clubId,
                       @RequestParam(value = "saison", required = false) Integer saison,
                       Model model) {

        List<Club> clubs = clubsVisibles();
        if (clubs.isEmpty()) {
            return "compta/sans-club";
        }
        Club club = clubChoisi(clubs, clubId);
        int annee = Season.parse(saison);

        contexte(model, club, clubs, annee);
        model.addAttribute("etat", cotisations.etat(club.getId(), annee));
        model.addAttribute("pistes", cotisations.pistes(club.getId()));
        model.addAttribute("bareme", cotisations.baremes(club.getId(), annee));
        model.addAttribute("moyens", PaymentMethod.values());
        return "compta/cotisations";
    }

    // ----------------------------------------------------------- rattacher

    @PostMapping("/rattacher")
    public String rattacher(@RequestParam("club") Long clubId,
                            @RequestParam("mouvement") Long entryId,
                            @RequestParam("personne") Long personId,
                            @RequestParam(value = "saison", required = false) Integer saison,
                            RedirectAttributes redirect) {

        CashEntry mouvement = cotisations.rattacher(entryId, personId, saison,
                currentUser.requireMonitor());
        redirect.addFlashAttribute("info",
                mouvement.getAmountLabel() + " EUR rattachés à "
                        + mouvement.getPerson().getFirstName() + " "
                        + mouvement.getPerson().getLastName()
                        + " pour la saison " + Season.label(mouvement.getFeeSeason()) + ".");
        return retour(clubId, saison);
    }

    @PostMapping("/{id}/detacher")
    public String detacher(@PathVariable Long id,
                           @RequestParam("club") Long clubId,
                           @RequestParam(value = "saison", required = false) Integer saison,
                           RedirectAttributes redirect) {

        cotisations.detacher(id);
        redirect.addFlashAttribute("info",
                "Versement détaché. Il reste au livre, en recette, sans membre rattaché.");
        return retour(clubId, saison);
    }

    /** Un versement qui n'est pas passe par la banque : l'espece du dimanche. */
    @PostMapping("/inscrire")
    public String inscrire(@RequestParam("club") Long clubId,
                           @RequestParam("personne") Long personId,
                           @RequestParam("saison") Integer saison,
                           @RequestParam("montant") String montant,
                           @RequestParam(value = "date", required = false) String quand,
                           @RequestParam(value = "moyen", required = false) String moyen,
                           RedirectAttributes redirect) {

        List<Club> clubs = clubsVisibles();
        Club club = clubChoisi(clubs, clubId);
        try {
            CashEntry mouvement = cotisations.inscrire(club, personId, Season.parse(saison),
                    centimes(montant), date(quand), null,
                    moyen == null || moyen.isBlank() ? null : PaymentMethod.valueOf(moyen),
                    currentUser.requireMonitor());
            redirect.addFlashAttribute("info",
                    "Cotisation de " + mouvement.getAmountLabel() + " EUR inscrite au livre.");
        } catch (IllegalArgumentException e) {
            redirect.addFlashAttribute("error", e.getMessage());
        }
        return retour(clubId, saison);
    }

    // -------------------------------------------------------------- bareme

    @PostMapping("/bareme")
    public String ajouterTarif(@RequestParam("club") Long clubId,
                               @RequestParam("saison") Integer saison,
                               @RequestParam("libelle") String libelle,
                               @RequestParam("montant") String montant,
                               @RequestParam(value = "cursus", required = false) String cursus,
                               RedirectAttributes redirect) {

        List<Club> clubs = clubsVisibles();
        Club club = clubChoisi(clubs, clubId);
        try {
            cotisations.enregistrerBareme(club, Season.parse(saison), libelle, centimes(montant),
                    cursus == null || cursus.isBlank() ? null : BeltCategory.valueOf(cursus),
                    currentUser.requireMonitor());
            redirect.addFlashAttribute("info", "Tarif enregistré.");
        } catch (IllegalArgumentException e) {
            redirect.addFlashAttribute("error", e.getMessage());
        } catch (org.springframework.dao.DataIntegrityViolationException e) {
            redirect.addFlashAttribute("error",
                    "Un tarif porte déjà ce nom pour cette saison.");
        }
        return retour(clubId, saison);
    }

    @PostMapping("/bareme/{id}/supprimer")
    public String supprimerTarif(@PathVariable Long id,
                                 @RequestParam("club") Long clubId,
                                 @RequestParam(value = "saison", required = false) Integer saison,
                                 RedirectAttributes redirect) {

        cotisations.supprimerBareme(id);
        redirect.addFlashAttribute("info", "Tarif supprimé.");
        return retour(clubId, saison);
    }

    @PostMapping("/bareme/reprendre")
    public String reprendreBareme(@RequestParam("club") Long clubId,
                                  @RequestParam("saison") Integer saison,
                                  RedirectAttributes redirect) {

        List<Club> clubs = clubsVisibles();
        Club club = clubChoisi(clubs, clubId);
        int vers = Season.parse(saison);
        int repris = cotisations.reprendreBareme(club, vers - 1, vers, currentUser.requireMonitor());
        redirect.addFlashAttribute("info", repris == 0
                ? "Rien à reprendre : la saison " + Season.label(vers - 1) + " n'a pas de tarif."
                : repris + " tarif(s) repris de la saison " + Season.label(vers - 1) + ".");
        return retour(clubId, saison);
    }

    // ---------------------------------------------------------------- aides

    private String retour(Long clubId, Integer saison) {
        return "redirect:/compta/cotisations?club=" + clubId
                + "&saison=" + Season.parse(saison);
    }

    /**
     * Un montant saisi a la main, en centimes.
     *
     * <p>La virgule belge et le point anglais sont acceptes tous les deux :
     * refuser l'un des deux aurait fait perdre des saisies sur un detail de
     * clavier.</p>
     */
    static long centimes(String saisi) {
        if (saisi == null || saisi.isBlank()) {
            throw new IllegalArgumentException("Le montant est vide");
        }
        String propre = saisi.trim().replace(" ", "").replace(",", ".");
        try {
            return Math.round(Double.parseDouble(propre) * 100);
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("« " + saisi + " » n'est pas un montant");
        }
    }

    private LocalDate date(String saisi) {
        if (saisi == null || saisi.isBlank()) {
            return LocalDate.now();
        }
        try {
            return LocalDate.parse(saisi);
        } catch (RuntimeException e) {
            return LocalDate.now();
        }
    }

    private void contexte(Model model, Club club, List<Club> clubs, int saison) {
        model.addAttribute("club", club);
        model.addAttribute("clubs", clubs);
        model.addAttribute("plusieursClubs", clubs.size() > 1);
        model.addAttribute("saison", saison);
        model.addAttribute("saisons", Season.recentes());
        model.addAttribute("saisonPrecedente", Season.label(saison - 1));
        model.addAttribute("cursus", BeltCategory.values());
        model.addAttribute("mutuellesConnues", Mutuelles.connues().size());
        // L'onglet « Exercice » du menu attend une annee civile ; la saison n'en
        // est pas une. On lui donne l'annee ou la saison commence, faute de quoi
        // le lien pointerait sur un exercice qui n'existe pas.
        model.addAttribute("annee", saison);
        model.addAttribute("annees", List.of(saison));
    }

    private List<Club> clubsVisibles() {
        List<Club> visibles = new ArrayList<>();
        for (Club club : clubService.allClubs()) {
            if (guard.canAccessClub(club.getId())) {
                visibles.add(club);
            }
        }
        return visibles;
    }

    private Club clubChoisi(List<Club> clubs, Long demande) {
        if (demande != null) {
            for (Club club : clubs) {
                if (demande.equals(club.getId())) {
                    return club;
                }
            }
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Ce club ne vous est pas accessible");
        }
        Long actif = currentUser.requirePrincipal().getClubId();
        for (Club club : clubs) {
            if (club.getId().equals(actif)) {
                return club;
            }
        }
        return clubs.get(0);
    }
}
