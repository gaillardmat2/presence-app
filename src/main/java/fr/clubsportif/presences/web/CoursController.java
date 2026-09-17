package fr.clubsportif.presences.web;

import fr.clubsportif.presences.domain.Belt;
import fr.clubsportif.presences.domain.BeltCategory;
import fr.clubsportif.presences.domain.Club;
import fr.clubsportif.presences.domain.CoursSeance;
import fr.clubsportif.presences.domain.FamilleDefense;
import fr.clubsportif.presences.security.AccessGuard;
import fr.clubsportif.presences.security.CurrentUser;
import fr.clubsportif.presences.service.ClubService;
import fr.clubsportif.presences.service.CoursCatalogueService;
import fr.clubsportif.presences.service.CoursDirectives;
import fr.clubsportif.presences.service.CoursGenerationService;
import fr.clubsportif.presences.service.CoursService;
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
import java.time.YearMonth;
import java.time.format.TextStyle;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Le module Cours : le programme technique du club, et le calendrier qu'il
 * engendre.
 *
 * <h2>Qui entre, et pour y faire quoi</h2>
 * {@code /cours/**} n'a pas de regle d'URL dans la configuration de securite,
 * pour la meme raison que les sondages : le club vient d'un parametre, pas du
 * chemin, et une regle d'URL ne saurait pas lequel. Le tri se fait ici, a
 * chaque entree, avec deux droits distincts — <em>ouvrir</em> le module, qui
 * s'accorde moniteur par moniteur, et <em>ecrire</em> le catalogue, qui reste
 * au gerant du club.
 */
@Controller
@RequestMapping("/cours")
public class CoursController {

    private final CoursCatalogueService catalogue;
    private final CoursGenerationService generation;
    private final CoursService cours;
    private final ClubService clubService;
    private final CurrentUser currentUser;
    private final AccessGuard guard;

    public CoursController(CoursCatalogueService catalogue,
                           CoursGenerationService generation,
                           CoursService cours,
                           ClubService clubService,
                           CurrentUser currentUser,
                           AccessGuard guard) {
        this.catalogue = catalogue;
        this.generation = generation;
        this.cours = cours;
        this.clubService = clubService;
        this.currentUser = currentUser;
        this.guard = guard;
    }

    // ------------------------------------------------------------ calendrier

    @GetMapping({"", "/"})
    public String calendrier(@RequestParam(name = "club", required = false) Long clubId,
                             @RequestParam(name = "mois", required = false) String moisDemande,
                             Model model) {
        List<Club> clubs = clubsVisibles();
        if (clubs.isEmpty()) {
            return "cours/sans-club";
        }
        Club club = clubChoisi(clubs, clubId);
        guard.requireCours(club.getId());
        contexte(model, club, clubs);

        YearMonth mois = mois(moisDemande);
        LocalDate debut = mois.atDay(1);
        LocalDate fin = mois.atEndOfMonth();

        List<CoursSeance> duMois = cours.calendrier(club, debut, fin);
        model.addAttribute("mois", mois);
        model.addAttribute("moisLibelle", libelle(mois));
        model.addAttribute("moisPrecedent", mois.minusMonths(1));
        model.addAttribute("moisSuivant", mois.plusMonths(1));
        model.addAttribute("jours", parJour(duMois));
        model.addAttribute("aucuneSeance", duMois.isEmpty());
        model.addAttribute("pretAGenerer", catalogue.pretAGenerer(club));
        model.addAttribute("peutEcrire", guard.canEditCours(club.getId()));
        model.addAttribute("finDeSaison", CoursGenerationService.finDeSaison(LocalDate.now()));
        return "cours/calendrier";
    }

    // ------------------------------------------------------------- catalogue

    @GetMapping("/catalogue")
    public String catalogue(@RequestParam(name = "club", required = false) Long clubId, Model model) {
        List<Club> clubs = clubsVisibles();
        if (clubs.isEmpty()) {
            return "cours/sans-club";
        }
        Club club = clubChoisi(clubs, clubId);
        guard.requireCours(club.getId());
        contexte(model, club, clubs);

        model.addAttribute("attaques", catalogue.attaques(club));
        model.addAttribute("attaquesActives", catalogue.attaquesActives(club));
        model.addAttribute("cles", catalogue.cles(club));
        model.addAttribute("clesActives", catalogue.clesActives(club));
        model.addAttribute("techniques", catalogue.techniques(club));
        model.addAttribute("familles", FamilleDefense.toutes());
        model.addAttribute("ceintures", Belt.of(BeltCategory.ADULTE));
        model.addAttribute("peutEcrire", guard.canEditCours(club.getId()));
        return "cours/catalogue";
    }

    @PostMapping("/catalogue/attaque")
    public String ajouterAttaque(@RequestParam("club") Long clubId,
                                 @RequestParam("nom") String nom,
                                 RedirectAttributes redirect) {
        Club club = clubEcrivable(clubId);
        try {
            catalogue.ajouterAttaque(club, nom);
            redirect.addFlashAttribute("info", "Attaque ajoutée.");
        } catch (ResponseStatusException e) {
            redirect.addFlashAttribute("error", e.getReason());
        }
        return "redirect:/cours/catalogue?club=" + clubId;
    }

    @PostMapping("/catalogue/cle")
    public String ajouterCle(@RequestParam("club") Long clubId,
                             @RequestParam("nom") String nom,
                             RedirectAttributes redirect) {
        Club club = clubEcrivable(clubId);
        try {
            catalogue.ajouterCle(club, nom);
            redirect.addFlashAttribute("info", "Clé finale ajoutée.");
        } catch (ResponseStatusException e) {
            redirect.addFlashAttribute("error", e.getReason());
        }
        return "redirect:/cours/catalogue?club=" + clubId;
    }

    @PostMapping("/catalogue/technique")
    public String ajouterTechnique(@RequestParam("club") Long clubId,
                                   @RequestParam("attaque") Long attaqueId,
                                   @RequestParam("nom") String nom,
                                   @RequestParam(name = "famille", required = false) String famille,
                                   @RequestParam(name = "niveau", required = false) String niveau,
                                   @RequestParam(name = "cles", required = false) List<Long> cles,
                                   RedirectAttributes redirect) {
        Club club = clubEcrivable(clubId);
        try {
            catalogue.ajouterTechnique(club, attaqueId, nom,
                    FamilleDefense.parse(famille), Belt.parse(niveau), cles);
            redirect.addFlashAttribute("info", "Défense ajoutée au programme.");
        } catch (ResponseStatusException e) {
            redirect.addFlashAttribute("error", e.getReason());
        }
        return "redirect:/cours/catalogue?club=" + clubId;
    }

    @PostMapping("/catalogue/technique/{id}/basculer")
    public String basculerTechnique(@PathVariable Long id, @RequestParam("club") Long clubId,
                                    RedirectAttributes redirect) {
        catalogue.basculerTechnique(clubEcrivable(clubId), id);
        redirect.addFlashAttribute("info", "Programme mis à jour.");
        return "redirect:/cours/catalogue?club=" + clubId;
    }

    @PostMapping("/catalogue/attaque/{id}/basculer")
    public String basculerAttaque(@PathVariable Long id, @RequestParam("club") Long clubId,
                                  RedirectAttributes redirect) {
        catalogue.basculerAttaque(clubEcrivable(clubId), id);
        redirect.addFlashAttribute("info", "Programme mis à jour.");
        return "redirect:/cours/catalogue?club=" + clubId;
    }

    @PostMapping("/catalogue/cle/{id}/basculer")
    public String basculerCle(@PathVariable Long id, @RequestParam("club") Long clubId,
                              RedirectAttributes redirect) {
        catalogue.basculerCle(clubEcrivable(clubId), id);
        redirect.addFlashAttribute("info", "Programme mis à jour.");
        return "redirect:/cours/catalogue?club=" + clubId;
    }

    // ------------------------------------------------------------ generation

    @PostMapping("/generer")
    public String generer(@RequestParam("club") Long clubId, RedirectAttributes redirect) {
        Club club = clubEcrivable(clubId);
        CoursGenerationService.Bilan bilan = generation.genererLeClub(club);
        if (bilan.seancesEcrites() == 0 && bilan.avertissements().isEmpty()) {
            redirect.addFlashAttribute("info",
                    "Rien à générer : tous les cours de la saison existent déjà et portent un retour.");
        } else if (bilan.seancesEcrites() > 0) {
            redirect.addFlashAttribute("info", bilan.seancesEcrites()
                    + " cours générés jusqu'au 30 juin.");
        }
        if (!bilan.avertissements().isEmpty()) {
            redirect.addFlashAttribute("error", String.join(" ", bilan.avertissements()));
        }
        return "redirect:/cours?club=" + clubId;
    }

    // ------------------------------------------------------------ une seance

    @GetMapping("/seance/{id}")
    public String seance(@PathVariable Long id,
                         @RequestParam(name = "club", required = false) Long clubId,
                         Model model) {
        List<Club> clubs = clubsVisibles();
        if (clubs.isEmpty()) {
            return "cours/sans-club";
        }
        Club club = clubChoisi(clubs, clubId);
        guard.requireCours(club.getId());
        contexte(model, club, clubs);

        CoursSeance seance = cours.seance(id, club);
        model.addAttribute("seance", seance);
        model.addAttribute("consigne", CoursDirectives.resumeDe(seance.getConsigne()));
        model.addAttribute("dateLibelle", jourLibelle(seance.getDate()));
        model.addAttribute("peutEcrire", guard.canEditCours(club.getId()));
        // Deux conditions pour ouvrir le champ de retour, et elles sont
        // distinctes : encadrer ce groupe-la — voir le POST plus bas — et que le
        // cours ait eu lieu. Un cours futur commente ne serait plus jamais
        // regenere : il resterait gele jusqu'en juin sur un tirage perime.
        model.addAttribute("peutCommenter",
                guard.canAccessGroup(seance.getGroup().getId())
                        && seance.getDate() != null && !seance.getDate().isAfter(LocalDate.now()));
        return "cours/seance";
    }

    @PostMapping("/seance/{id}/retour")
    public String retour(@PathVariable Long id,
                         @RequestParam("club") Long clubId,
                         @RequestParam(name = "commentaire", required = false) String commentaire,
                         RedirectAttributes redirect) {
        List<Club> clubs = clubsVisibles();
        Club club = clubChoisi(clubs, clubId);
        guard.requireCours(club.getId());
        // Ouvrir le module dans ce club ne suffit pas a reecrire le programme
        // d'un groupe qu'on n'encadre pas : un retour regenere toute la fin de
        // saison de ce groupe-la. La meme regle que partout ailleurs —
        // encadrant du groupe, ou gerant du club.
        guard.requireGroupAccess(cours.groupeDe(id, club));

        CoursService.Suite suite = cours.enregistrerRetour(id, club, commentaire,
                currentUser.requireMonitor());
        if (suite == null) {
            // Rien dit, rien fait : le club l'a demande ainsi, et c'est ce qui
            // permet d'ouvrir un cours sans craindre de rebattre le trimestre.
            redirect.addFlashAttribute("info", "Aucune remarque : les cours suivants restent inchangés.");
        } else {
            StringBuilder message = new StringBuilder("Retour enregistré. ");
            message.append(suite.seancesRefaites()).append(" cours à venir régénérés");
            if (suite.isInterpretee() && suite.consigne() != null && !suite.consigne().isBlank()) {
                message.append(" — consigne retenue : « ").append(suite.consigne()).append(" »");
            }
            message.append('.');
            redirect.addFlashAttribute("info", message.toString());
        }
        return "redirect:/cours/seance/" + id + "?club=" + clubId;
    }

    // --------------------------------------------------------------- outils

    private void contexte(Model model, Club club, List<Club> clubs) {
        model.addAttribute("club", club);
        model.addAttribute("clubs", clubs);
        model.addAttribute("plusieursClubs", clubs.size() > 1);
    }

    /** Les clubs ou le module Cours a ete ouvert a cette personne. */
    private List<Club> clubsVisibles() {
        List<Club> visibles = new ArrayList<>();
        for (Club club : clubService.allClubs()) {
            if (guard.canUseCours(club.getId())) {
                visibles.add(club);
            }
        }
        return visibles;
    }

    private Club clubChoisi(List<Club> clubs, Long demande) {
        if (clubs.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Le module Cours ne vous est pas ouvert");
        }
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

    /** Un club ou l'on a le droit d'ecrire le programme. Leve sinon. */
    private Club clubEcrivable(Long clubId) {
        Club club = clubChoisi(clubsVisibles(), clubId);
        guard.requireEditCours(club.getId());
        return club;
    }

    private YearMonth mois(String demande) {
        if (demande == null || demande.isBlank()) {
            return YearMonth.now();
        }
        try {
            return YearMonth.parse(demande.trim());
        } catch (Exception e) {
            // Un mois illisible dans l'adresse ramene au mois courant : c'est
            // une navigation, pas une saisie, et une 400 n'y apprendrait rien.
            return YearMonth.now();
        }
    }

    /** Les seances du mois, groupees par date : c'est ainsi qu'on lit un calendrier. */
    private List<Journee> parJour(List<CoursSeance> seances) {
        Map<LocalDate, List<CoursSeance>> parDate = new LinkedHashMap<>();
        for (CoursSeance seance : seances) {
            parDate.computeIfAbsent(seance.getDate(), d -> new ArrayList<>()).add(seance);
        }
        List<Journee> journees = new ArrayList<>();
        for (Map.Entry<LocalDate, List<CoursSeance>> entree : parDate.entrySet()) {
            journees.add(new Journee(entree.getKey(), jourLibelle(entree.getKey()), entree.getValue()));
        }
        return journees;
    }

    /** Une date et les cours qui s'y tiennent, un par groupe. */
    public record Journee(LocalDate date, String libelle, List<CoursSeance> seances) {

        public LocalDate getDate() {
            return date;
        }

        public String getLibelle() {
            return libelle;
        }

        public List<CoursSeance> getSeances() {
            return seances;
        }

        public boolean isPassee() {
            return date != null && date.isBefore(LocalDate.now());
        }
    }

    private static String jourLibelle(LocalDate date) {
        if (date == null) {
            return "";
        }
        String jour = date.getDayOfWeek().getDisplayName(TextStyle.FULL, Locale.FRENCH);
        String mois = date.getMonth().getDisplayName(TextStyle.FULL, Locale.FRENCH);
        return majuscule(jour) + " " + date.getDayOfMonth() + " " + mois + " " + date.getYear();
    }

    private static String libelle(YearMonth mois) {
        return majuscule(mois.getMonth().getDisplayName(TextStyle.FULL, Locale.FRENCH))
                + " " + mois.getYear();
    }

    private static String majuscule(String mot) {
        return mot.isEmpty() ? mot : mot.substring(0, 1).toUpperCase(Locale.FRENCH) + mot.substring(1);
    }
}
