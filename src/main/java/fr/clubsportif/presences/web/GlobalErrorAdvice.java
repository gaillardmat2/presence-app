package fr.clubsportif.presences.web;

import fr.clubsportif.presences.security.CurrentUser;
import fr.clubsportif.presences.service.MailReceipts;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import org.springframework.web.servlet.support.RequestContextUtils;

import java.util.Map;

/**
 * Traitement des situations previsibles qui ne sont pas des erreurs techniques.
 */
@ControllerAdvice
public class GlobalErrorAdvice {

    private final CurrentUser currentUser;
    private final MailReceipts mailReceipts;

    public GlobalErrorAdvice(CurrentUser currentUser, MailReceipts mailReceipts) {
        this.currentUser = currentUser;
        this.mailReceipts = mailReceipts;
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

        currentUser.principal().ifPresent(principal -> model.addAttribute("me", principal));
        model.addAttribute("message", exception.getMessage());
        model.addAttribute("adminSide", GlobalModelAdvice.isAdminSide(request));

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
