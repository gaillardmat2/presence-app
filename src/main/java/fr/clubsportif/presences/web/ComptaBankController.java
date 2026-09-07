package fr.clubsportif.presences.web;

import fr.clubsportif.presences.domain.BankStatement;
import fr.clubsportif.presences.domain.Club;
import fr.clubsportif.presences.domain.StatementFormat;
import fr.clubsportif.presences.security.AccessGuard;
import fr.clubsportif.presences.security.CurrentUser;
import fr.clubsportif.presences.service.BankImportService;
import fr.clubsportif.presences.service.BankMailboxService;
import fr.clubsportif.presences.service.CashBookService;
import fr.clubsportif.presences.service.ClubService;
import fr.clubsportif.presences.service.ExerciceExportService;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * Le compte en banque du club : importer les extraits, et sortir l'exercice.
 *
 * <h2>Le format est declare, pas devine</h2>
 * Un CSV pris pour un CODA ne produirait pas une erreur mais des lignes vides,
 * et personne ne saurait pourquoi. La personne dit donc ce qu'elle importe.
 *
 * <h2>Le club se resout avant toute lecture</h2>
 * Comme partout dans la comptabilite : celui demande s'il est accessible, le
 * club actif sinon, et un identifiant inaccessible est refuse plutot que
 * silencieusement remplace.
 */
@Controller
@RequestMapping("/compta")
public class ComptaBankController {

    private final BankImportService banque;
    private final BankMailboxService boite;
    private final CashBookService comptabilite;
    private final ExerciceExportService export;
    private final ClubService clubService;
    private final CurrentUser currentUser;
    private final AccessGuard guard;

    public ComptaBankController(BankImportService banque,
                                BankMailboxService boite,
                                CashBookService comptabilite,
                                ExerciceExportService export,
                                ClubService clubService,
                                CurrentUser currentUser,
                                AccessGuard guard) {
        this.banque = banque;
        this.boite = boite;
        this.comptabilite = comptabilite;
        this.export = export;
        this.clubService = clubService;
        this.currentUser = currentUser;
        this.guard = guard;
    }

    // -------------------------------------------------------------- banque

    @GetMapping("/banque")
    public String banque(@RequestParam(value = "club", required = false) Long clubId,
                         @RequestParam(value = "annee", required = false) Integer annee,
                         Model model) {

        List<Club> clubs = clubsVisibles();
        if (clubs.isEmpty()) {
            return "compta/sans-club";
        }
        Club club = clubChoisi(clubs, clubId);
        int exercice = exercice(annee);

        contexte(model, club, clubs, exercice);
        model.addAttribute("extraits", banque.extraits(club.getId()));
        model.addAttribute("lignes", banque.lignes(club.getId(), exercice));
        model.addAttribute("formats", StatementFormat.values());
        model.addAttribute("boiteConfiguree", boite.isConfiguree());
        model.addAttribute("boiteSansExpediteur", boite.isSansExpediteur());
        model.addAttribute("derniereReleve", boite.getDernier());
        return "compta/banque";
    }

    @PostMapping("/banque/importer")
    public String importer(@RequestParam(value = "club", required = false) Long clubId,
                           @RequestParam("format") String format,
                           @RequestParam("fichier") MultipartFile fichier,
                           RedirectAttributes redirect) {

        List<Club> clubs = clubsVisibles();
        if (clubs.isEmpty()) {
            return "redirect:/compta";
        }
        Club club = clubChoisi(clubs, clubId);

        try {
            BankImportService.Resultat resultat = banque.importer(
                    club, fichier, StatementFormat.valueOf(format), currentUser.requireMonitor());

            redirect.addFlashAttribute("info", resultat.inscrits() + " ligne(s) importee(s)"
                    + (resultat.doublons() == 0
                       ? "."
                       : ", " + resultat.doublons() + " deja presente(s) et ignoree(s)."));
            return "redirect:/compta/banque/extrait/" + resultat.extrait().getId();

        } catch (BankImportService.ImportException e) {
            // Le message du lecteur dit ce qui manque — quels en-tetes ont ete
            // vus, par exemple. Le remplacer par « import impossible » serait
            // retirer exactement ce qui permet de corriger.
            redirect.addFlashAttribute("error", e.getMessage());
            return "redirect:/compta/banque?club=" + club.getId();
        } catch (IllegalArgumentException e) {
            redirect.addFlashAttribute("error", "Format d'extrait inconnu.");
            return "redirect:/compta/banque?club=" + club.getId();
        }
    }

    /**
     * Releve la boite mail a la demande.
     *
     * <p>Le bouton ne double pas la tache nocturne : il la rattrape. Sur une
     * instance gratuite qui s'endort, une tache planifiee ne s'execute que si
     * le service tourne a l'heure dite — et personne ne peut le garantir.</p>
     */
    @PostMapping("/banque/relever")
    public String relever(@RequestParam(value = "club", required = false) Long clubId,
                          RedirectAttributes redirect) {

        List<Club> clubs = clubsVisibles();
        if (clubs.isEmpty()) {
            return "redirect:/compta";
        }
        Club club = clubChoisi(clubs, clubId);

        BankMailboxService.Rapport rapport = boite.relever();
        redirect.addFlashAttribute("info", rapport.extraits() == 0
                ? "Releve terminee : aucun extrait inscrit."
                : "Releve terminee : " + rapport.extraits() + " extrait(s), "
                        + rapport.lignes() + " ligne(s) inscrite(s).");
        return "redirect:/compta/banque?club=" + club.getId();
    }

    /** Ce qu'un import vient de produire : on le lit avant de s'y fier. */
    @GetMapping("/banque/extrait/{id}")
    public String extrait(@PathVariable Long id, Model model) {
        BankStatement extrait = banque.requireExtrait(id);
        Club club = extrait.getClub();
        List<Club> clubs = clubsVisibles();

        contexte(model, club, clubs, extrait.getImportedAt().atZone(
                java.time.ZoneId.systemDefault()).getYear());
        model.addAttribute("extrait", extrait);
        model.addAttribute("lignes", banque.lignesDe(id));
        return "compta/extrait";
    }

    @PostMapping("/banque/extrait/{id}/supprimer")
    public String supprimerExtrait(@PathVariable Long id, RedirectAttributes redirect) {
        BankStatement extrait = banque.requireExtrait(id);
        Long clubId = extrait.getClub().getId();
        try {
            banque.supprimer(id);
            redirect.addFlashAttribute("info", "Extrait supprime, avec ses lignes.");
        } catch (BankImportService.ImportException e) {
            redirect.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/compta/banque?club=" + clubId;
    }

    // ------------------------------------------------------------- export

    /** L'exercice en classeur : etat annuel, livre, banque. */
    @GetMapping("/exercice.xlsx")
    public ResponseEntity<byte[]> classeur(@RequestParam(value = "club", required = false) Long clubId,
                                           @RequestParam(value = "annee", required = false) Integer annee) {
        List<Club> clubs = clubsVisibles();
        if (clubs.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Aucun club accessible");
        }
        Club club = clubChoisi(clubs, clubId);
        int exercice = exercice(annee);

        byte[] fichier = export.classeur(club, exercice,
                comptabilite.livre(club.getId(), exercice),
                banque.lignes(club.getId(), exercice));

        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(
                        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        "attachment; filename=\"" + export.nomDeFichier(club, exercice) + "\"")
                .body(fichier);
    }

    /** La meme chose a l'ecran, mise en page pour l'impression. */
    @GetMapping("/exercice/imprimer")
    public String imprimer(@RequestParam(value = "club", required = false) Long clubId,
                           @RequestParam(value = "annee", required = false) Integer annee,
                           Model model) {

        List<Club> clubs = clubsVisibles();
        if (clubs.isEmpty()) {
            return "compta/sans-club";
        }
        Club club = clubChoisi(clubs, clubId);
        int exercice = exercice(annee);

        var mouvements = comptabilite.livre(club.getId(), exercice);

        contexte(model, club, clubs, exercice);
        model.addAttribute("mouvements", mouvements);
        model.addAttribute("totaux", comptabilite.totaux(mouvements));
        model.addAttribute("recettes", comptabilite.parRubrique(mouvements,
                fr.clubsportif.presences.domain.CashDirection.RECETTE));
        model.addAttribute("depenses", comptabilite.parRubrique(mouvements,
                fr.clubsportif.presences.domain.CashDirection.DEPENSE));
        model.addAttribute("editeLe", LocalDate.now());
        return "compta/exercice";
    }

    // -------------------------------------------------------------- outils

    private void contexte(Model model, Club club, List<Club> clubs, int annee) {
        model.addAttribute("club", club);
        model.addAttribute("clubs", clubs);
        model.addAttribute("plusieursClubs", clubs.size() > 1);
        model.addAttribute("annee", annee);
        model.addAttribute("annees", exercices());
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

    private int exercice(Integer annee) {
        int courante = LocalDate.now().getYear();
        if (annee == null || annee < courante - 20 || annee > courante + 1) {
            return courante;
        }
        return annee;
    }

    private List<Integer> exercices() {
        List<Integer> annees = new ArrayList<>();
        int courante = LocalDate.now().getYear();
        for (int a = courante; a >= courante - 5; a--) {
            annees.add(a);
        }
        return annees;
    }
}
