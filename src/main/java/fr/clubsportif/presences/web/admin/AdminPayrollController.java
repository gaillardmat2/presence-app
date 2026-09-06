package fr.clubsportif.presences.web.admin;

import fr.clubsportif.presences.domain.Club;
import fr.clubsportif.presences.security.AccessGuard;
import fr.clubsportif.presences.service.ClubService;
import fr.clubsportif.presences.service.PayrollExportService;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;

/**
 * Extraction des prestations des moniteurs, pour le calcul des payes.
 *
 * <h2>Qui y a droit</h2>
 * L'administrateur systeme, et le gerant de club — pour son club seulement. La
 * regle n'est pas ecrite dans l'URL mais dans {@link #clubsVisibles} : chaque
 * telechargement recalcule la liste des clubs autorises et n'interroge la base
 * que sur ceux-la. Un identifiant de club glisse dans l'adresse ne donne donc
 * rien de plus que ce que la personne peut deja voir.
 *
 * <p>L'URL vit sous {@code /admin} et non sous {@code /admin/systeme}, qui est
 * reserve au role systeme par la configuration de securite : un gerant de club
 * n'y aurait jamais acces.</p>
 */
@Controller
@RequestMapping("/admin/prestations")
public class AdminPayrollController {

    private final PayrollExportService payroll;
    private final ClubService clubService;
    private final AccessGuard guard;

    public AdminPayrollController(PayrollExportService payroll,
                                  ClubService clubService,
                                  AccessGuard guard) {
        this.payroll = payroll;
        this.clubService = clubService;
        this.guard = guard;
    }

    @GetMapping
    public String page(Model model) {
        List<Club> clubs = clubsVisibles(null);
        YearMonth moisEnCours = YearMonth.now();

        // Les douze derniers mois : la paie se fait sur le mois ecoule, parfois
        // sur celui d'avant quand un encodage tarde.
        //
        // Le libelle est calcule ici et non dans le gabarit. Un T(TextStyle)
        // dans une expression a deja coute une erreur 500 sur la fiche club, et
        // cet ecran-la n'a encore jamais ete rendu en production : autant ne pas
        // l'apprendre de la meme facon.
        List<Option> mois = new ArrayList<>();
        for (int i = 0; i < 12; i++) {
            YearMonth m = moisEnCours.minusMonths(i);
            mois.add(new Option(m.toString(), libelle(m)));
        }

        List<Integer> annees = new ArrayList<>();
        for (int a = LocalDate.now().getYear(); a >= LocalDate.now().getYear() - 4; a--) {
            annees.add(a);
        }

        model.addAttribute("clubs", clubs);
        model.addAttribute("moisPossibles", mois);
        model.addAttribute("anneesPossibles", annees);
        model.addAttribute("moisChoisi", moisEnCours.toString());
        model.addAttribute("anneeChoisie", LocalDate.now().getYear());
        model.addAttribute("plusieursClubs", clubs.size() > 1);
        return "admin/prestations";
    }

    @GetMapping("/mois.xlsx")
    public ResponseEntity<byte[]> parMois(@RequestParam("mois") String mois,
                                          @RequestParam(value = "club", required = false) Long clubId) {
        YearMonth periode = lireMois(mois);
        byte[] classeur = payroll.mois(clubsVisibles(clubId), periode);
        return fichier(payroll.nomDeFichier(periode), classeur);
    }

    @GetMapping("/annee.xlsx")
    public ResponseEntity<byte[]> parAnnee(@RequestParam("annee") int annee,
                                           @RequestParam(value = "club", required = false) Long clubId) {
        byte[] classeur = payroll.annee(clubsVisibles(clubId), annee);
        return fichier(payroll.nomDeFichier(annee), classeur);
    }

    /**
     * Les clubs sur lesquels la personne peut extraire. Sans parametre, tous
     * ceux qu'elle administre — un sysadmin sort ainsi la paie de toute
     * l'organisation en un fichier.
     */
    private List<Club> clubsVisibles(Long clubId) {
        if (clubId != null) {
            guard.requireClubAccess(clubId);
            return List.of(clubService.requireClub(clubId));
        }
        List<Club> visibles = new ArrayList<>();
        for (Club club : clubService.allClubs()) {
            if (guard.canAccessClub(club.getId())) {
                visibles.add(club);
            }
        }
        return visibles;
    }

    /** Une entree de liste deroulante : la valeur postee, et ce qu'on lit. */
    public record Option(String valeur, String libelle) {

        public String getValeur() {
            return valeur;
        }

        public String getLibelle() {
            return libelle;
        }
    }

    /** « Octobre 2026 ». */
    private String libelle(YearMonth mois) {
        String nom = mois.getMonth().getDisplayName(
                java.time.format.TextStyle.FULL, java.util.Locale.FRENCH);
        return nom.substring(0, 1).toUpperCase(java.util.Locale.FRENCH)
                + nom.substring(1) + " " + mois.getYear();
    }

    private YearMonth lireMois(String valeur) {
        try {
            return YearMonth.parse(valeur);
        } catch (RuntimeException e) {
            return YearMonth.now();
        }
    }

    private ResponseEntity<byte[]> fichier(String nom, byte[] contenu) {
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(
                        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + nom + "\"")
                .body(contenu);
    }
}
