package fr.clubsportif.presences.web;

import fr.clubsportif.presences.service.AccountService;
import fr.clubsportif.presences.web.form.PasswordForm;
import jakarta.validation.Valid;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/** Connexion, activation de compte et mot de passe oublie. */
@Controller
public class AuthController {

    private final AccountService accountService;

    public AuthController(AccountService accountService) {
        this.accountService = accountService;
    }

    @GetMapping("/login")
    public String login() {
        return "auth/login";
    }

    @GetMapping("/acces-refuse")
    public String accessDenied() {
        return "auth/acces-refuse";
    }

    // ------------------------------------------------------ mot de passe oublie

    @GetMapping("/mot-de-passe-oublie")
    public String forgotForm() {
        return "auth/mot-de-passe-oublie";
    }

    @PostMapping("/mot-de-passe-oublie")
    public String forgot(@RequestParam("email") String email, RedirectAttributes redirect) {
        accountService.requestPasswordReset(email);
        // Reponse volontairement identique, que l'adresse existe ou non.
        redirect.addFlashAttribute("info",
                "Si un compte existe pour cette adresse, un e-mail vient d'etre envoye.");
        return "redirect:/mot-de-passe-oublie";
    }

    @GetMapping("/reinitialisation/{token}")
    public String resetForm(@PathVariable String token, Model model) {
        if (accountService.findUsableReset(token).isEmpty()) {
            model.addAttribute("expired", true);
            return "auth/reinitialisation";
        }
        model.addAttribute("token", token);
        model.addAttribute("passwordForm", new PasswordForm());
        return "auth/reinitialisation";
    }

    @PostMapping("/reinitialisation/{token}")
    public String reset(@PathVariable String token,
                        @Valid @ModelAttribute("passwordForm") PasswordForm form,
                        BindingResult binding,
                        Model model,
                        RedirectAttributes redirect) {
        if (!form.matches()) {
            binding.rejectValue("confirmation", "mismatch", "Les deux mots de passe ne sont pas identiques");
        }
        if (binding.hasErrors()) {
            model.addAttribute("token", token);
            return "auth/reinitialisation";
        }
        if (!accountService.resetPassword(token, form.getPassword())) {
            model.addAttribute("expired", true);
            return "auth/reinitialisation";
        }
        redirect.addFlashAttribute("info", "Mot de passe enregistre. Vous pouvez vous connecter.");
        return "redirect:/login";
    }

    // --------------------------------------------------------- activation

    @GetMapping("/inscription/{token}")
    public String registerForm(@PathVariable String token, Model model) {
        var invitation = accountService.findUsableInvitation(token);
        if (invitation.isEmpty()) {
            model.addAttribute("expired", true);
            return "auth/inscription";
        }
        model.addAttribute("token", token);
        model.addAttribute("monitor", invitation.get().getMonitor());
        model.addAttribute("passwordForm", new PasswordForm());
        return "auth/inscription";
    }

    @PostMapping("/inscription/{token}")
    public String register(@PathVariable String token,
                           @Valid @ModelAttribute("passwordForm") PasswordForm form,
                           BindingResult binding,
                           Model model,
                           RedirectAttributes redirect) {
        if (!form.matches()) {
            binding.rejectValue("confirmation", "mismatch", "Les deux mots de passe ne sont pas identiques");
        }
        var invitation = accountService.findUsableInvitation(token);
        if (invitation.isEmpty()) {
            model.addAttribute("expired", true);
            return "auth/inscription";
        }
        if (binding.hasErrors()) {
            model.addAttribute("token", token);
            model.addAttribute("monitor", invitation.get().getMonitor());
            return "auth/inscription";
        }
        accountService.completeRegistration(token, form.getPassword());
        redirect.addFlashAttribute("info", "Votre compte est actif. Connectez-vous avec votre adresse e-mail.");
        return "redirect:/login";
    }
}
