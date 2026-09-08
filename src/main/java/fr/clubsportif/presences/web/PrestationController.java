package fr.clubsportif.presences.web;

import fr.clubsportif.presences.security.CurrentUser;
import fr.clubsportif.presences.service.PrestationService;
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

import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * « Mes moniteurs » : leurs jours de presence, et la duree de chacun.
 *
 * <h2>Hors de l'administration, et volontairement</h2>
 * Un <strong>responsable de groupe</strong> n'est pas administrateur : il n'a
 * aucun acces a {@code /admin}. Or c'est lui qui sait combien de temps son
 * equipe a preste. Placer cet ecran sous {@code /admin} l'aurait ferme a la
 * seule personne qui en a l'usage quotidien.
 *
 * <p>Les gerants de club y accedent aussi, et l'administration renvoie ici
 * depuis sa liste des moniteurs : un seul ecran, deux portes. Ce que chacun voit
 * et peut modifier est decide ligne par ligne par
 * {@code AccessGuard.canRecordDuration} — administrateur du club, ou responsable
 * du groupe.</p>
 */
@Controller
@RequestMapping("/mes-moniteurs")
public class PrestationController {

    private final PrestationService prestations;
    private final CurrentUser currentUser;

    public PrestationController(PrestationService prestations, CurrentUser currentUser) {
        this.prestations = prestations;
        this.currentUser = currentUser;
    }

    @GetMapping
    public String liste(@RequestParam(value = "mois", required = false) String mois, Model model) {
        if (!prestations.peutQuelqueChose()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "Cet écran est réservé aux responsables de groupe et aux gérants de club");
        }
        YearMonth periode = lireMois(mois);

        contexte(model, periode);
        model.addAttribute("moniteurs", prestations.mesMoniteurs(
                periode.atDay(1), periode.atEndOfMonth()));
        return "prestations/liste";
    }

    @GetMapping("/{id}")
    public String fiche(@PathVariable Long id,
                        @RequestParam(value = "mois", required = false) String mois,
                        Model model) {
        YearMonth periode = lireMois(mois);

        contexte(model, periode);
        model.addAttribute("fiche", prestations.fiche(id,
                periode.atDay(1), periode.atEndOfMonth()));
        return "prestations/fiche";
    }

    /**
     * Enregistre les durees d'un moniteur, pour un mois.
     *
     * <p>Un seul envoi pour toute la feuille : corriger jour par jour, chacun
     * avec son aller-retour, aurait fait d'une relecture de fin de mois une
     * seance de clics.</p>
     */
    @PostMapping("/{id}")
    public String corriger(@PathVariable Long id,
                           @RequestParam(value = "ligne", required = false) Long[] lignes,
                           @RequestParam(value = "duree", required = false) String[] durees,
                           @RequestParam(value = "mois", required = false) String mois,
                           RedirectAttributes redirect) {
        try {
            int modifiees = prestations.corriger(lignes, durees, currentUser.requireMonitor());
            redirect.addFlashAttribute("info", modifiees == 0
                    ? "Aucune durée n'a changé."
                    : modifiees + " durée(s) enregistrée(s).");
        } catch (IllegalArgumentException e) {
            redirect.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/mes-moniteurs/" + id + (mois == null ? "" : "?mois=" + mois);
    }

    // ---------------------------------------------------------------- aides

    private void contexte(Model model, YearMonth periode) {
        // Les douze derniers mois : on relit le mois ecoule, parfois celui
        // d'avant quand un encodage tarde.
        List<Option> mois = new ArrayList<>();
        YearMonth courant = YearMonth.now();
        for (int i = 0; i < 12; i++) {
            YearMonth m = courant.minusMonths(i);
            mois.add(new Option(m.toString(), libelle(m)));
        }
        model.addAttribute("moisPossibles", mois);
        model.addAttribute("moisChoisi", periode.toString());
        model.addAttribute("periodeLibelle", libelle(periode));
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

    /**
     * « Octobre 2026 ». Calcule ici et non dans le gabarit : un
     * {@code T(TextStyle)} dans une expression a deja coute une erreur 500 sur
     * la fiche club.
     */
    private String libelle(YearMonth mois) {
        String nom = mois.getMonth().getDisplayName(
                java.time.format.TextStyle.FULL, Locale.FRENCH);
        return nom.substring(0, 1).toUpperCase(Locale.FRENCH)
                + nom.substring(1) + " " + mois.getYear();
    }

    /** Un mois illisible vaut le mois en cours : un ecran vaut mieux qu'une erreur. */
    private YearMonth lireMois(String valeur) {
        if (valeur == null || valeur.isBlank()) {
            return YearMonth.now();
        }
        try {
            YearMonth mois = YearMonth.parse(valeur);
            // Pas d'avenir, et pas d'archeologie : la liste deroulante propose
            // douze mois, et une valeur hors de cette fenetre vient d'ailleurs.
            if (mois.isAfter(YearMonth.now()) || mois.isBefore(YearMonth.now().minusMonths(60))) {
                return YearMonth.now();
            }
            return mois;
        } catch (RuntimeException e) {
            return YearMonth.now();
        }
    }

}
