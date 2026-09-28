package fr.clubsportif.presences.web;

import fr.clubsportif.presences.domain.Club;
import fr.clubsportif.presences.domain.QuestionType;
import fr.clubsportif.presences.domain.Survey;
import fr.clubsportif.presences.domain.SurveyAudience;
import fr.clubsportif.presences.domain.SurveyStatus;
import fr.clubsportif.presences.security.CurrentUser;
import fr.clubsportif.presences.service.ClubService;
import fr.clubsportif.presences.service.SurveyExportService;
import fr.clubsportif.presences.service.SurveyService;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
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
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * Le module Sondages, cote gestion : ecrire, publier, lire.
 *
 * <h2>Qui entre ici</h2>
 * {@code /sondages/**} est reserve aux gerants de club et aux administrateurs
 * systeme, par la configuration de securite. <em>Repondre</em>, en revanche, ne
 * passe pas par ce controleur : voir {@link SurveyAnswerController}, ou le
 * formulaire s'ouvre soit a toute personne connectee, soit a qui detient le
 * lien public.
 */
@Controller
@RequestMapping("/sondages")
public class SurveyController {

    private final SurveyService sondages;
    private final SurveyExportService export;
    private final ClubService clubService;
    private final CurrentUser currentUser;
    private final fr.clubsportif.presences.service.SharedPageVersionService pageVersions;

    public SurveyController(SurveyService sondages,
                            SurveyExportService export,
                            ClubService clubService,
                            CurrentUser currentUser,
                            fr.clubsportif.presences.service.SharedPageVersionService pageVersions) {
        this.sondages = sondages;
        this.export = export;
        this.clubService = clubService;
        this.currentUser = currentUser;
        this.pageVersions = pageVersions;
    }

    // ----------------------------------------------------------------- liste

    @GetMapping
    public String liste(@RequestParam(value = "club", required = false) Long clubId, Model model) {
        List<Club> clubs = clubsVisibles();
        if (clubs.isEmpty()) {
            return "sondages/sans-club";
        }
        Club club = clubChoisi(clubs, clubId);

        List<Survey> liste = sondages.duClub(club.getId());
        List<Compteur> compteurs = new ArrayList<>();
        for (Survey sondage : liste) {
            compteurs.add(new Compteur(sondage, sondages.nombreDeReponses(sondage.getId())));
        }

        contexte(model, club, clubs);
        model.addAttribute("sondages", compteurs);
        return "sondages/liste";
    }

    /** Un sondage et son nombre de reponses, pour la liste. */
    public record Compteur(Survey sondage, long reponses) {

        public Survey getSondage() {
            return sondage;
        }

        public long getReponses() {
            return reponses;
        }
    }

    // ---------------------------------------------------------------- fiche

    @GetMapping("/nouveau")
    public String nouveau(@RequestParam(value = "club", required = false) Long clubId, Model model) {
        List<Club> clubs = clubsVisibles();
        if (clubs.isEmpty()) {
            return "sondages/sans-club";
        }
        contexte(model, clubChoisi(clubs, clubId), clubs);
        model.addAttribute("sondage", null);
        model.addAttribute("audiences", SurveyAudience.values());
        model.addAttribute("types", QuestionType.values());
        return "sondages/formulaire";
    }

    @GetMapping("/{id}/modifier")
    public String modifierFiche(@PathVariable Long id, Model model) {
        Survey sondage = sondages.require(id);
        List<Club> clubs = clubsVisibles();
        contexte(model, sondage.getClub(), clubs);
        model.addAttribute("sondage", sondage);
        model.addAttribute("audiences", SurveyAudience.values());
        // Pose meme en modification, ou le bloc de questions ne s'affiche pas :
        // le gabarit passe ${types} au fragment avant d'evaluer le th:if, et un
        // argument absent y vaudrait une erreur 500.
        model.addAttribute("types", QuestionType.values());
        return "sondages/formulaire";
    }

    @PostMapping("/enregistrer")
    public String enregistrer(@RequestParam(value = "id", required = false) Long id,
                              @RequestParam("club") Long clubId,
                              @RequestParam("titre") String titre,
                              @RequestParam(value = "description", required = false) String description,
                              @RequestParam(value = "audience", required = false) String audience,
                              @RequestParam(value = "anonyme", defaultValue = "false") boolean anonyme,
                              @RequestParam(value = "ouvertureLe", required = false) String ouvertureLe,
                              @RequestParam(value = "clotureLe", required = false) String clotureLe,
                              @RequestParam(value = "intitule", required = false) String[] intitules,
                              @RequestParam(value = "type", required = false) String[] types,
                              @RequestParam(value = "aide", required = false) String[] aides,
                              @RequestParam(value = "propositions", required = false) String[] propositions,
                              @RequestParam(value = "obligatoire", required = false) String[] obligatoires,
                              RedirectAttributes redirect) {
        try {
            Survey sondage;
            if (id == null) {
                // Les questions ecrites sur la meme page partent avec la
                // fiche, dans la meme transaction : on ne separe pas en deux
                // gestes ce qui se pense d'un coup, et une ligne fautive annule
                // la creation plutot que de laisser un sondage vide derriere.
                Club club = clubChoisi(clubsVisibles(), clubId);
                sondage = sondages.creerAvecQuestions(club, titre, description,
                        SurveyAudience.parse(audience), anonyme,
                        date(ouvertureLe), date(clotureLe),
                        brouillons(intitules, types, aides, propositions, obligatoires),
                        currentUser.requireMonitor());
            } else {
                sondage = sondages.modifier(id, titre, description,
                        SurveyAudience.parse(audience), anonyme,
                        date(ouvertureLe), date(clotureLe));
            }
            return "redirect:/sondages/" + sondage.getId();
        } catch (IllegalArgumentException e) {
            redirect.addFlashAttribute("error", e.getMessage());
            return id == null
                    ? "redirect:/sondages/nouveau?club=" + clubId
                    : "redirect:/sondages/" + id + "/modifier";
        }
    }

    // ------------------------------------------------------------- questions

    @GetMapping("/{id}")
    public String questions(@PathVariable Long id, Model model) {
        Survey sondage = sondages.require(id);
        contexte(model, sondage.getClub(), clubsVisibles());
        model.addAttribute("sondage", sondage);
        model.addAttribute("questions", sondages.questionsDe(id));
        model.addAttribute("types", QuestionType.values());
        model.addAttribute("reponses", sondages.nombreDeReponses(id));
        model.addAttribute("statuts", SurveyStatus.values());

        // Une adresse COMPLETE, et non un chemin. « /s/AbCd » ne se colle pas
        // dans un e-mail : celui qui le recoit n'a pas de quoi le completer, et
        // ce lien s'adresse justement a des gens qui ne connaissent pas le site.
        // Elle est construite a partir de la requete, ForwardedHeaderFilter
        // ayant deja retabli le protocole et le nom d'hote vus par le visiteur —
        // sans quoi on afficherait l'adresse interne du conteneur.
        String base = ServletUriComponentsBuilder.fromCurrentContextPath().build().toUriString();
        model.addAttribute("lienPublic", sondage.getPublicToken() == null
                ? null : base + "/s/" + sondage.getPublicToken());
        model.addAttribute("lienInterne", base + "/repondre/" + sondage.getId());
        model.addAttribute("liveEmpreinte", pageVersions.sondage(id));
        model.addAttribute("liveUrl", "/live/sondages/" + id);
        return "sondages/questions";
    }

    /**
     * Ajoute les questions du formulaire — une, ou quinze.
     *
     * <p>Un seul point d'entree : le formulaire envoie toujours des listes
     * paralleles, longues d'un element quand il n'y a qu'une question. Deux
     * endpoints auraient fini par valider differemment, et l'ecran a une seule
     * rubrique n'aurait plus correspondu au code.</p>
     */
    @PostMapping("/{id}/questions")
    public String ajouterQuestions(@PathVariable Long id,
                                   @RequestParam(value = "intitule", required = false) String[] intitules,
                                   @RequestParam(value = "type", required = false) String[] types,
                                   @RequestParam(value = "aide", required = false) String[] aides,
                                   @RequestParam(value = "propositions", required = false) String[] propositions,
                                   @RequestParam(value = "obligatoire", required = false) String[] obligatoires,
                                   RedirectAttributes redirect) {
        try {
            int ajoutees = sondages.ajouterQuestions(id,
                    brouillons(intitules, types, aides, propositions, obligatoires));
            redirect.addFlashAttribute("info", ajoutees == 0
                    ? "Rien à ajouter : aucun intitulé n'était rempli."
                    : ajoutees + " question(s) ajoutée(s).");
        } catch (IllegalArgumentException e) {
            redirect.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/sondages/" + id;
    }

    /**
     * Recompose les blocs a partir des listes paralleles du formulaire.
     *
     * <p>« Obligatoire » arrive a part, comme une liste de rangs, et non comme
     * une case par bloc : une case non cochee n'est pas transmise, et la
     * colonne se serait decalee des le premier bloc laisse libre — la question 4
     * aurait herite du caractere obligatoire de la question 2.</p>
     */
    private List<SurveyService.Brouillon> brouillons(String[] intitules, String[] types,
                                                     String[] aides, String[] propositions,
                                                     String[] obligatoires) {
        List<SurveyService.Brouillon> blocs = new ArrayList<>();
        if (intitules == null) {
            return blocs;
        }
        List<String> rangsObligatoires = obligatoires == null
                ? List.of() : List.of(obligatoires);

        for (int i = 0; i < intitules.length; i++) {
            blocs.add(new SurveyService.Brouillon(
                    QuestionType.parse(valeur(types, i)),
                    intitules[i],
                    valeur(aides, i),
                    rangsObligatoires.contains(String.valueOf(i)),
                    valeur(propositions, i)));
        }
        return blocs;
    }

    /** La i-eme valeur d'une liste qui peut etre plus courte, ou absente. */
    private String valeur(String[] valeurs, int i) {
        return valeurs == null || i >= valeurs.length ? null : valeurs[i];
    }

    @PostMapping("/{id}/questions/{questionId}/supprimer")
    public String supprimerQuestion(@PathVariable Long id, @PathVariable Long questionId,
                                    RedirectAttributes redirect) {
        try {
            sondages.supprimerQuestion(questionId);
        } catch (IllegalArgumentException e) {
            redirect.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/sondages/" + id;
    }

    @PostMapping("/{id}/questions/{questionId}/deplacer")
    public String deplacerQuestion(@PathVariable Long id, @PathVariable Long questionId,
                                   @RequestParam("sens") String sens,
                                   RedirectAttributes redirect) {
        try {
            sondages.deplacerQuestion(questionId, "haut".equals(sens));
        } catch (IllegalArgumentException e) {
            redirect.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/sondages/" + id;
    }

    // ----------------------------------------------------------------- etats

    @PostMapping("/{id}/etat")
    public String changerEtat(@PathVariable Long id,
                              @RequestParam("statut") String statut,
                              RedirectAttributes redirect) {
        try {
            SurveyStatus vise = SurveyStatus.parse(statut);
            if (vise == null) {
                throw new IllegalArgumentException("État inconnu");
            }
            switch (vise) {
                case OUVERT -> {
                    sondages.ouvrir(id);
                    redirect.addFlashAttribute("info",
                            "Sondage ouvert. Ses questions ne peuvent plus changer.");
                }
                case FERME -> {
                    sondages.fermer(id);
                    redirect.addFlashAttribute("info",
                            "Sondage fermé. Les résultats restent consultables.");
                }
                case BROUILLON -> {
                    sondages.remettreEnBrouillon(id);
                    redirect.addFlashAttribute("info", "Sondage remis en brouillon.");
                }
            }
        } catch (IllegalArgumentException e) {
            redirect.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/sondages/" + id;
    }

    @PostMapping("/{id}/supprimer")
    public String supprimer(@PathVariable Long id, RedirectAttributes redirect) {
        Survey sondage = sondages.require(id);
        Long clubId = sondage.getClub().getId();
        sondages.supprimer(id);
        redirect.addFlashAttribute("info", "Sondage supprimé, réponses comprises.");
        return "redirect:/sondages?club=" + clubId;
    }

    // ------------------------------------------------------------- resultats

    @GetMapping("/{id}/resultats")
    public String resultats(@PathVariable Long id, Model model) {
        SurveyService.Resultats resultats = sondages.resultats(id);
        contexte(model, resultats.getSondage().getClub(), clubsVisibles());
        model.addAttribute("sondage", resultats.getSondage());
        model.addAttribute("resultats", resultats);
        model.addAttribute("liveEmpreinte", pageVersions.sondage(id));
        model.addAttribute("liveUrl", "/live/sondages/" + id);
        return "sondages/resultats";
    }

    @GetMapping("/{id}/resultats.xlsx")
    public ResponseEntity<byte[]> exporter(@PathVariable Long id) {
        SurveyService.Resultats resultats = sondages.resultats(id);
        byte[] classeur = export.classeur(resultats);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        "attachment; filename=\""
                                + export.nomDeFichier(resultats.getSondage().getTitle()) + "\"")
                .contentType(MediaType.parseMediaType(
                        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .body(classeur);
    }

    // ---------------------------------------------------------------- aides

    private LocalDate date(String saisi) {
        if (saisi == null || saisi.isBlank()) {
            return null;
        }
        try {
            return LocalDate.parse(saisi);
        } catch (RuntimeException e) {
            return null;
        }
    }

    private void contexte(Model model, Club club, List<Club> clubs) {
        model.addAttribute("club", club);
        model.addAttribute("clubs", clubs);
        model.addAttribute("plusieursClubs", clubs.size() > 1);
    }

    /**
     * Les clubs ou l'on peut ecrire un sondage : ceux dont on est membre.
     *
     * <p>Et non ceux qu'on administre : depuis que les sondages sont ouverts a
     * tous, un moniteur doit pouvoir interroger son propre groupe. Ce qu'il
     * verra ensuite dans ce club se limite a ses propres sondages — c'est
     * {@code SurveyService} qui le decide, pas cette liste.</p>
     */
    private List<Club> clubsVisibles() {
        List<Club> visibles = new ArrayList<>();
        for (Club club : clubService.allClubs()) {
            if (sondages.membreDe(club.getId())) {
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
