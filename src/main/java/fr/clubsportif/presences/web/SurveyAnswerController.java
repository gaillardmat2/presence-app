package fr.clubsportif.presences.web;

import fr.clubsportif.presences.domain.Monitor;
import fr.clubsportif.presences.domain.Survey;
import fr.clubsportif.presences.domain.SurveyAudience;
import fr.clubsportif.presences.security.CurrentUser;
import fr.clubsportif.presences.service.SurveyService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Repondre a un sondage.
 *
 * <h2>Deux portes, deux publics</h2>
 * <ul>
 *   <li>{@code /s/{jeton}} — le lien public. Ouvert sans compte : le jeton
 *       <em>est</em> l'autorisation. Toujours anonyme, parce qu'un lien ne sait
 *       pas qui le suit.</li>
 *   <li>{@code /repondre/{id}} — le sondage interne. Demande un compte de
 *       l'application, mais <strong>pas</strong> le role de gerant : ecrire un
 *       sondage est un travail de gestion, y repondre non.</li>
 * </ul>
 *
 * <p>C'est pourquoi ce controleur n'est pas dans {@code /sondages}, ou la
 * securite exige un role d'administration. Une seule ligne de configuration
 * mal placee aurait ferme le formulaire a ceux a qui il est adresse.</p>
 */
@Controller
public class SurveyAnswerController {

    private final SurveyService sondages;
    private final CurrentUser currentUser;

    public SurveyAnswerController(SurveyService sondages, CurrentUser currentUser) {
        this.sondages = sondages;
        this.currentUser = currentUser;
    }

    // ---------------------------------------------------------- lien public

    @GetMapping("/s/{jeton}")
    public String formulairePublic(@PathVariable String jeton, Model model, HttpSession session) {
        Survey sondage = sondages.parJeton(jeton);
        return preparer(model, sondage, "/s/" + jeton, null, session, "public-" + sondage.getId());
    }

    @PostMapping("/s/{jeton}")
    public String repondrePublic(@PathVariable String jeton,
                                 @RequestParam(value = "jetonEnvoi", required = false) String jetonEnvoi,
                                 HttpServletRequest request,
                                 HttpSession session,
                                 RedirectAttributes redirect) {
        Survey sondage = sondages.parJeton(jeton);
        String merci = "redirect:/s/" + jeton + "/merci";
        String formulaire = "redirect:/s/" + jeton;
        String portee = "public-" + sondage.getId();

        if (!FormIdempotency.consommer(session, portee, jetonEnvoi)) {
            redirect.addFlashAttribute("info",
                    "Vos réponses ont déjà été enregistrées.");
            return merci;
        }

        try {
            SurveyService.ResultatReponse resultat =
                    sondages.repondre(sondage, valeurs(request, sondage), null);
            if (resultat.dejaPrise()) {
                redirect.addFlashAttribute("info",
                        "Vos réponses ont déjà été enregistrées.");
            }
            return merci;
        } catch (IllegalArgumentException e) {
            FormIdempotency.remettre(session, portee, jetonEnvoi);
            redirect.addFlashAttribute("error", e.getMessage());
            return formulaire;
        } catch (DataIntegrityViolationException e) {
            redirect.addFlashAttribute("info",
                    "Vos réponses ont déjà été enregistrées.");
            return merci;
        }
    }

    @GetMapping("/s/{jeton}/merci")
    public String merciPublic(@PathVariable String jeton, Model model) {
        model.addAttribute("sondage", sondages.parJeton(jeton));
        return "sondages/merci";
    }

    // ------------------------------------------------------- sondage interne

    @GetMapping("/repondre/{id}")
    public String formulaireInterne(@PathVariable Long id, Model model, HttpSession session) {
        Survey sondage = interne(id);
        Monitor moi = currentUser.requireMonitor();
        if (sondages.aDejaRepondu(id, moi.getId())) {
            model.addAttribute("sondage", sondage);
            model.addAttribute("dejaRepondu", true);
            return "sondages/merci";
        }
        return preparer(model, sondage, "/repondre/" + id, moi, session, "interne-" + id);
    }

    @PostMapping("/repondre/{id}")
    public String repondreInterne(@PathVariable Long id,
                                  @RequestParam(value = "jetonEnvoi", required = false) String jetonEnvoi,
                                  HttpServletRequest request,
                                  HttpSession session,
                                  RedirectAttributes redirect) {
        Survey sondage = interne(id);
        String merci = "redirect:/repondre/" + id + "/merci";
        String formulaire = "redirect:/repondre/" + id;
        String portee = "interne-" + id;

        if (!FormIdempotency.consommer(session, portee, jetonEnvoi)) {
            redirect.addFlashAttribute("info",
                    "Vos réponses ont déjà été enregistrées.");
            return merci;
        }

        try {
            SurveyService.ResultatReponse resultat =
                    sondages.repondre(sondage, valeurs(request, sondage), currentUser.requireMonitor());
            if (resultat.dejaPrise()) {
                redirect.addFlashAttribute("info",
                        "Vous avez déjà répondu à ce sondage.");
            }
            return merci;
        } catch (IllegalArgumentException e) {
            FormIdempotency.remettre(session, portee, jetonEnvoi);
            redirect.addFlashAttribute("error", e.getMessage());
            return formulaire;
        } catch (DataIntegrityViolationException e) {
            redirect.addFlashAttribute("info",
                    "Vous avez déjà répondu à ce sondage.");
            return merci;
        }
    }

    @GetMapping("/repondre/{id}/merci")
    public String merciInterne(@PathVariable Long id, Model model) {
        model.addAttribute("sondage", interne(id));
        model.addAttribute("dejaRepondu", false);
        return "sondages/merci";
    }

    /**
     * Le sondage interne designe par son identifiant.
     *
     * <p>Volontairement sans controle de club : un sondage interne s'adresse a
     * qui recoit le lien parmi les personnes connectees, et rien n'oblige un
     * repondant a appartenir au club qui interroge. Ce qui est verrouille, c'est
     * qu'un sondage <em>public</em> ne s'ouvre pas par cette porte — sinon un
     * identifiant devine remplacerait le jeton.</p>
     */
    private Survey interne(Long id) {
        Survey sondage = sondages.requireSansClub(id);
        if (sondage.getAudience() != SurveyAudience.CONNECTES) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Sondage introuvable");
        }
        return sondage;
    }

    /**
     * Prepare l'affichage, ou le message qui explique pourquoi il n'y a rien a
     * remplir.
     *
     * <p>« Pas encore ouvert » et « termine » ne se disent pas de la meme
     * facon : la premiere invite a revenir, la seconde non.</p>
     */
    private String preparer(Model model, Survey sondage, String action, Monitor moi,
                            HttpSession session, String porteeIdempotence) {
        model.addAttribute("sondage", sondage);
        model.addAttribute("action", action);
        model.addAttribute("questions", sondages.questionsDe(sondage.getId()));
        model.addAttribute("moi", moi);
        if (!sondage.isOuvertMaintenant()) {
            return "sondages/indisponible";
        }
        model.addAttribute("jetonEnvoi", FormIdempotency.emettre(session, porteeIdempotence));
        return "sondages/repondre";
    }

    /**
     * Ce que le formulaire renvoie, par identifiant de question.
     *
     * <p>Les champs sont nommes {@code q<id>}. On lit les parametres plutot que
     * de declarer une liaison : le formulaire est construit a la volee, et son
     * jeu de champs change d'un sondage a l'autre. Rien de ce qui est lu ici
     * n'est de confiance — {@code SurveyService.valider} confronte chaque valeur
     * a la question.</p>
     */
    private Map<Long, List<String>> valeurs(HttpServletRequest request, Survey sondage) {
        Map<Long, List<String>> resultat = new LinkedHashMap<>();
        for (var question : sondages.questionsDe(sondage.getId())) {
            String[] brutes = request.getParameterValues("q" + question.getId());
            List<String> valeurs = new ArrayList<>();
            if (brutes != null) {
                for (String valeur : brutes) {
                    valeurs.add(valeur);
                }
            }
            resultat.put(question.getId(), valeurs);
        }
        return resultat;
    }
}
