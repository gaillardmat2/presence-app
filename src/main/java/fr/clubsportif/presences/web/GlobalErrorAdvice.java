package fr.clubsportif.presences.web;

import fr.clubsportif.presences.security.CurrentUser;
import fr.clubsportif.presences.service.MailReceipts;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import org.springframework.web.servlet.support.RequestContextUtils;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.web.ErrorResponse;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.servlet.ModelAndView;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import java.net.URI;
import java.util.Map;
import java.util.UUID;

/**
 * Ce que voit l'utilisateur quand quelque chose ne va pas.
 *
 * <h2>Deux familles</h2>
 * Les situations previsibles qui ne sont pas des erreurs (un compte sans
 * groupe, une base sans club) ont chacune leur gestionnaire, plus bas, qui
 * mene a l'ecran qui les explique.
 *
 * <p>Tout le reste passe par {@link #toutLeReste}. La regle est simple : on
 * renvoie l'utilisateur sur la page d'ou il venait, et une fenetre lui dit,
 * en francais simple, ce qui s'est passe et quoi faire. Fermer la fenetre le
 * laisse sur cette page. S'il n'y a pas de page precedente connue, la page
 * d'erreur montre la meme fenetre, et la fermer revient en arriere.</p>
 */
@ControllerAdvice
public class GlobalErrorAdvice {

    private final CurrentUser currentUser;
    private final MailReceipts mailReceipts;

    public GlobalErrorAdvice(CurrentUser currentUser, MailReceipts mailReceipts) {
        this.currentUser = currentUser;
        this.mailReceipts = mailReceipts;
    }

    private static final Logger LOG = LoggerFactory.getLogger(GlobalErrorAdvice.class);

    /** Une erreur expliquee : un titre court, une phrase pour l'utilisateur, un code HTTP. */
    record Explication(String titre, String message, HttpStatus statut) { }

    /**
     * Toute erreur qui n'a pas de gestionnaire plus precis.
     *
     * <p>Trois cas, selon ce qui a fait la demande :</p>
     * <ul>
     *   <li>un script (fetch) : il recoit la reponse en JSON, avec le meme texte,
     *       et peut l'afficher avec window.afficherErreur ;</li>
     *   <li>une page ouverte depuis une autre page de l'application : retour sur
     *       cette page, avec la fenetre d'erreur ;</li>
     *   <li>sinon (adresse tapee, lien perime) : la page d'erreur, avec la meme
     *       fenetre.</li>
     * </ul>
     *
     * <p>Une image, une feuille de style ou un script manquant ne declenchent
     * aucune fenetre : ce n'est pas l'utilisateur qui les a demandes.</p>
     */
    @ExceptionHandler(Exception.class)
    public ModelAndView toutLeReste(Exception exception,
                                    HttpServletRequest request,
                                    HttpServletResponse response,
                                    RedirectAttributes redirect) throws Exception {

        // Pas connecte : c'est a Spring Security de mener a la page de connexion.
        if (exception instanceof AuthenticationException) {
            throw exception;
        }

        Explication explication = journaliser(exception, expliquer(exception), request);

        if (!demandeDePage(request)) {
            response.setStatus(explication.statut().value());
            if (accepteJson(request)) {
                response.setContentType("application/json;charset=UTF-8");
                response.getWriter().write("{\"titre\":" + json(explication.titre())
                        + ",\"message\":" + json(explication.message()) + "}");
            }
            // Une ressource (image, style, script) : le code suffit.
            // Rendre null dit a Spring que la reponse est deja ecrite.
            return null;
        }

        String precedente = pagePrecedente(request);
        if (precedente != null) {
            redirect.addFlashAttribute("erreurTitre", explication.titre());
            redirect.addFlashAttribute("erreurMessage", explication.message());
            return new ModelAndView("redirect:" + precedente);
        }

        ModelAndView vue = new ModelAndView("error");
        vue.setStatus(explication.statut());
        vue.addObject("status", explication.statut().value());
        vue.addObject("erreurTitre", explication.titre());
        vue.addObject("erreurMessage", explication.message());
        vue.addObject("erreurRetour", "arriere");
        currentUser.principal().ifPresent(principal -> {
            vue.addObject("me", principal);
            vue.addObject("menu", Navigation.pour(principal, request.getServletPath(), false));
        });
        return vue;
    }

    /**
     * Le texte affiche, selon le genre d'erreur. Les phrases parlent a la
     * personne qui tient le telephone : ce qui s'est passe, et quoi faire.
     */
    static Explication expliquer(Exception exception) {
        if (exception instanceof AccessDeniedException) {
            return new Explication("Accès refusé",
                    "Tu n'as pas le droit de faire cette action. Si tu penses que c'est une erreur, "
                            + "demande à un responsable du club.", HttpStatus.FORBIDDEN);
        }
        if (exception instanceof NoResourceFoundException) {
            return new Explication("Page introuvable",
                    "Cette page n'existe pas ou plus. Le lien est peut-être ancien.", HttpStatus.NOT_FOUND);
        }
        if (exception instanceof MaxUploadSizeExceededException) {
            return new Explication("Fichier trop lourd",
                    "Le fichier envoyé est trop gros. Essaie avec une photo plus petite ou un autre fichier.",
                    HttpStatus.PAYLOAD_TOO_LARGE);
        }
        if (exception instanceof ObjectOptimisticLockingFailureException) {
            return new Explication("Modifié entre-temps",
                    "Quelqu'un a modifié cette fiche en même temps que toi. Recharge la page "
                            + "et refais ta modification.", HttpStatus.CONFLICT);
        }
        if (exception instanceof DataIntegrityViolationException) {
            return new Explication("Action impossible",
                    "Cette action entre en conflit avec ce qui est déjà enregistré : un doublon, "
                            + "ou un élément encore utilisé ailleurs.", HttpStatus.CONFLICT);
        }
        if (exception instanceof MissingServletRequestParameterException
                || exception instanceof MethodArgumentTypeMismatchException) {
            return new Explication("Demande incomplète",
                    "Il manque une information, ou le lien utilisé est abîmé. Reviens en arrière et réessaie.",
                    HttpStatus.BAD_REQUEST);
        }
        if (exception instanceof ErrorResponse reponse) {
            // ResponseStatusException et les erreurs web de Spring : leur code
            // dit de quel genre d'erreur il s'agit, leur raison est souvent deja
            // une phrase ecrite pour l'utilisateur (« Sondage introuvable »).
            HttpStatus statut = statut(reponse.getStatusCode());
            String raison = reponse.getBody().getDetail();
            return switch (statut) {
                case NOT_FOUND -> new Explication("Introuvable",
                        phrase(raison, "Cet élément n'existe pas, ou a été supprimé."), statut);
                case FORBIDDEN -> new Explication("Accès refusé",
                        phrase(raison, "Tu n'as pas accès à cette page."), statut);
                default -> statut.is4xxClientError()
                        ? new Explication("Action impossible",
                                phrase(raison, "Cette demande n'a pas pu être traitée."), statut)
                        : technique();
            };
        }
        if (exception instanceof IllegalArgumentException || exception instanceof IllegalStateException) {
            // Les services de l'application s'en servent pour refuser une
            // saisie, avec une phrase en francais : on la montre telle quelle.
            String message = exception.getMessage();
            if (message != null && message.contains(" ")) {
                return new Explication("Action impossible", message, HttpStatus.BAD_REQUEST);
            }
        }
        return technique();
    }

    /** L'erreur que personne n'a prevue. Le code permet de la retrouver dans les journaux. */
    private static Explication technique() {
        return new Explication("Quelque chose n'a pas marché",
                "Un problème technique est survenu. Ce n'est pas ta faute : réessaie dans un instant. "
                        + "Si ça recommence, préviens un responsable.", HttpStatus.INTERNAL_SERVER_ERROR);
    }

    private static String phrase(String raison, String parDefaut) {
        if (raison == null || raison.isBlank() || !raison.contains(" ")) {
            return parDefaut;
        }
        return raison.endsWith(".") ? raison : raison + ".";
    }

    private static HttpStatus statut(HttpStatusCode code) {
        HttpStatus statut = HttpStatus.resolve(code.value());
        return statut == null ? HttpStatus.INTERNAL_SERVER_ERROR : statut;
    }

    /**
     * Les erreurs techniques sont ecrites avec leur pile, et un code court
     * ajoute au message rendu : c'est ce code qu'on lira a l'administrateur, et qu'on
     * cherchera dans les journaux de Render. Les autres, attendues, tiennent
     * en une ligne.
     */
    private Explication journaliser(Exception exception, Explication explication, HttpServletRequest request) {
        if (!explication.statut().is5xxServerError()) {
            LOG.info("Refus {} sur {} {} : {}", explication.statut().value(),
                    request.getMethod(), request.getRequestURI(), exception.getMessage());
            return explication;
        }
        String code = UUID.randomUUID().toString().substring(0, 8).toUpperCase();
        LOG.error("Erreur {} sur {} {}", code, request.getMethod(), request.getRequestURI(), exception);
        return new Explication(explication.titre(),
                explication.message() + "\nCode à donner : " + code, explication.statut());
    }

    /** Une navigation de l'utilisateur (lien, formulaire), et non un script ou une image. */
    private static boolean demandeDePage(HttpServletRequest request) {
        String accept = request.getHeader("Accept");
        return accept != null && accept.contains("text/html")
                && request.getHeader("X-Requested-With") == null;
    }

    /** Un texte en JSON, entre guillemets, avec les caracteres speciaux echappes. */
    private static String json(String texte) {
        StringBuilder sortie = new StringBuilder("\"");
        for (char c : texte.toCharArray()) {
            switch (c) {
                case '"' -> sortie.append("\\\"");
                case '\\' -> sortie.append("\\\\");
                case '\n' -> sortie.append("\\n");
                case '\r' -> sortie.append("\\r");
                case '\t' -> sortie.append("\\t");
                default -> {
                    if (c < 0x20) {
                        sortie.append(String.format("\\u%04x", (int) c));
                    } else {
                        sortie.append(c);
                    }
                }
            }
        }
        return sortie.append('"').toString();
    }

    private static boolean accepteJson(HttpServletRequest request) {
        String accept = request.getHeader("Accept");
        return accept == null || accept.contains("json") || accept.contains("*/*");
    }

    /**
     * La page d'ou l'utilisateur venait, si elle est de cette application et
     * n'est pas celle qui vient d'echouer (on tournerait en rond). Seul le
     * chemin est garde : jamais de redirection vers un autre site.
     */
    static String pagePrecedente(HttpServletRequest request) {
        String referer = request.getHeader("Referer");
        if (referer == null || referer.isBlank()) {
            return null;
        }
        try {
            URI uri = URI.create(referer);
            if (uri.getHost() != null && !uri.getHost().equalsIgnoreCase(request.getServerName())) {
                return null;
            }
            String chemin = uri.getRawPath();
            if (chemin == null || chemin.isEmpty() || !chemin.startsWith("/") || chemin.startsWith("//")) {
                return null;
            }
            if ("GET".equalsIgnoreCase(request.getMethod()) && chemin.equals(request.getRequestURI())) {
                return null;
            }
            return uri.getRawQuery() == null ? chemin : chemin + "?" + uri.getRawQuery();
        } catch (IllegalArgumentException illisible) {
            return null;
        }
    }

    /**
     * Un compte sans groupe n'est pas une anomalie : c'est l'etat normal d'un
     * moniteur qui vient d'etre cree. Il voit donc une page qui l'explique et
     * lui propose de demander son rattachement, au lieu d'une page d'erreur.
     *
     * Tout le modele est alimente ici. Une vue rendue depuis un gestionnaire
     * d'exception ne recoit ni les attributs de GlobalModelAdvice, ni les
     * messages flash : sans ce recopiage, la confirmation d'envoi n'apparaitrait
     * jamais sur cette page — precisement celle depuis laquelle la demande part.
     */
    @ExceptionHandler(NoGroupAssignedException.class)
    public String handleNoGroup(NoGroupAssignedException exception,
                                HttpServletRequest request,
                                Model model) {

        // Ces pages sont rendues ici, hors du parcours normal : GlobalModelAdvice
        // n'y passe pas. On leur donne la personne et le menu nous-memes, pour
        // qu'elles ne soient pas une impasse.
        currentUser.principal().ifPresent(principal -> {
            model.addAttribute("me", principal);
            model.addAttribute("menu", Navigation.pour(principal, request.getServletPath(), false));
        });
        model.addAttribute("message", exception.getMessage());

        Map<String, ?> flash = RequestContextUtils.getInputFlashMap(request);
        if (flash != null) {
            copy(flash, model, "info");
            copy(flash, model, "error");
        }

        if ("GET".equalsIgnoreCase(request.getMethod())) {
            mailReceipts.consume().ifPresent(receipt -> model.addAttribute("mailReceipt", receipt));
        }

        return "sans-groupe";
    }

    /**
     * Base neuve ou fraichement remise a zero : il n'y a pas d'erreur, il y a un
     * premier club a creer. On redirige donc vers l'ecran qui permet de le
     * faire, avec la phrase qui dit pourquoi on y est.
     */
    @ExceptionHandler(NoClubYetException.class)
    public String handleNoClub(NoClubYetException exception, RedirectAttributes redirect) {
        redirect.addFlashAttribute("info", exception.getMessage());
        return "redirect:/admin/clubs";
    }

    /**
     * Un groupe sans jour d'entrainement : la feuille d'appel n'a aucune date a
     * proposer. On renvoie vers la liste des groupes, avec la phrase qui dit
     * quoi corriger.
     */
    @ExceptionHandler(NoTrainingDayException.class)
    public String handleNoTrainingDay(NoTrainingDayException exception, RedirectAttributes redirect) {
        redirect.addFlashAttribute("error", exception.getMessage());
        return "redirect:/admin/groupes";
    }

    private void copy(Map<String, ?> flash, Model model, String cle) {
        Object valeur = flash.get(cle);
        if (valeur != null) {
            model.addAttribute(cle, valeur);
        }
    }
}
