package fr.clubsportif.presences.web.admin;

import fr.clubsportif.presences.domain.Club;
import fr.clubsportif.presences.domain.Season;
import fr.clubsportif.presences.security.AccessGuard;
import fr.clubsportif.presences.security.CurrentUser;
import fr.clubsportif.presences.service.ClubService;
import fr.clubsportif.presences.service.CotisationService;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/**
 * L'onglet Cotisations de l'administration : qui a paye, qui non.
 *
 * <p>Sous {@code /admin/**}, donc reserve aux gerants de club et a
 * l'administrateur systeme par {@code SecurityConfig} ; chaque geste verifie en
 * plus le club de la personne concernee.</p>
 */
@Controller
@RequestMapping("/admin/cotisations")
public class AdminCotisationController {

    private final CotisationService cotisations;
    private final ClubService clubService;
    private final AdminSupport support;
    private final CurrentUser currentUser;
    private final AccessGuard guard;

    public AdminCotisationController(CotisationService cotisations,
                                     ClubService clubService,
                                     AdminSupport support,
                                     CurrentUser currentUser,
                                     AccessGuard guard) {
        this.cotisations = cotisations;
        this.clubService = clubService;
        this.support = support;
        this.currentUser = currentUser;
        this.guard = guard;
    }

    @GetMapping
    public String liste(@RequestParam(value = "club", required = false) Long clubId,
                        @RequestParam(value = "saison", required = false) Integer saison,
                        @RequestParam(value = "groupe", required = false) Long groupId,
                        @RequestParam(value = "filtre", required = false) String filtre,
                        Model model) {
        Club club = support.prepare(model, clubId);
        if (groupId != null) {
            guard.requireGroupAccess(groupId);
        }
        int choisie = cotisations.saison(saison);
        CotisationService.Filtre f = CotisationService.Filtre.parse(filtre);

        model.addAttribute("saison", choisie);
        model.addAttribute("saisonLibelle", Season.label(choisie));
        model.addAttribute("saisons", cotisations.saisons());
        model.addAttribute("saisonCourante", Season.courante());
        model.addAttribute("groups", clubService.groupsOf(club));
        model.addAttribute("selectedGroupId", groupId);
        model.addAttribute("filtre", f.getCle());
        model.addAttribute("etat", cotisations.etat(club.getId(), choisie, groupId, f));
        return "admin/cotisations";
    }

    /**
     * Le meme etat que l'ecran, en classeur. La saison, le groupe et le filtre
     * paye / non paye voyagent dans l'adresse : le fichier est la liste
     * affichee, pas une autre. L'adresse est sous {@code /admin/**}, donc les
     * memes roles que la page, et {@code etat} verifie encore le club.
     */
    @GetMapping("/export.xlsx")
    public ResponseEntity<byte[]> exporter(@RequestParam(value = "club", required = false) Long clubId,
                                           @RequestParam(value = "saison", required = false) Integer saison,
                                           @RequestParam(value = "groupe", required = false) Long groupId,
                                           @RequestParam(value = "filtre", required = false) String filtre) {
        Club club = support.resolveClub(clubId);
        String groupe = null;
        if (groupId != null) {
            guard.requireGroupAccess(groupId);
            var demande = clubService.requireGroup(groupId);
            if (demande.getClub().getId().equals(club.getId())) {
                groupe = demande.getName();
            }
        }
        int choisie = cotisations.saison(saison);
        CotisationService.Filtre f = CotisationService.Filtre.parse(filtre);
        CotisationService.Etat etat = cotisations.etat(club.getId(), choisie, groupId, f);

        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(
                        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .header("Content-Disposition", "attachment; filename=\""
                        + CotisationService.nomDeFichier(club.getName(), groupe, choisie, f) + "\"")
                .body(CotisationService.classeur(etat, choisie));
    }

    /**
     * Coche ou decoche.
     *
     * <p>{@code cible} dit si {@code id} est une personne, un eleve ou un
     * moniteur. La fiche eleve n'envoie rien : c'est alors l'eleve, comme
     * avant. {@code retour} ne prend que deux valeurs connues : une adresse
     * de retour libre ferait de ce formulaire une redirection ouverte.</p>
     */
    @PostMapping("/{id}")
    public String marquer(@PathVariable Long id,
                          @RequestParam("saison") Integer saison,
                          @RequestParam("paye") boolean paye,
                          @RequestParam(value = "cible", required = false) String cible,
                          @RequestParam(value = "club", required = false) Long clubId,
                          @RequestParam(value = "retour", required = false) String retour,
                          @RequestParam(value = "groupe", required = false) Long groupId,
                          @RequestParam(value = "filtre", required = false) String filtre,
                          RedirectAttributes redirect) {
        CotisationService.Marque marque;
        try {
            var auteur = currentUser.requireMonitor();
            marque = switch (cible == null ? "eleve" : cible) {
                case "personne" -> cotisations.marquerPersonne(id, clubId, saison, paye, auteur);
                case "moniteur" -> cotisations.marquerMoniteur(id, clubId, saison, paye, auteur);
                default -> cotisations.marquer(id, saison, paye, auteur);
            };
            redirect.addFlashAttribute("info", marque.nom() + (paye
                    ? " : cotisation " + Season.label(saison) + " payée."
                    : " : cotisation " + Season.label(saison) + " remise à non payée."));
        } catch (ResponseStatusException e) {
            if (e.getStatusCode().value() != 400) {
                throw e;
            }
            redirect.addFlashAttribute("error", e.getReason());
            return "redirect:/admin/cotisations";
        }

        if ("fiche".equals(retour) && marque.studentId() != null) {
            return "redirect:/admin/eleves/" + marque.studentId();
        }
        StringBuilder adresse = new StringBuilder("redirect:/admin/cotisations?club=")
                .append(marque.clubId())
                .append("&saison=").append(saison)
                .append("&filtre=").append(CotisationService.Filtre.parse(filtre).getCle());
        if (groupId != null) {
            adresse.append("&groupe=").append(groupId);
        }
        return adresse.toString();
    }
}
