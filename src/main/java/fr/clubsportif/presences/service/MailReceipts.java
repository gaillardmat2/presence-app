package fr.clubsportif.presences.service;

import org.springframework.stereotype.Component;
import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.context.request.RequestContextHolder;

import java.util.Optional;

/**
 * Accusés d'envoi des e-mails, à destination de l'utilisateur.
 *
 * L'exigence est qu'un envoi d'e-mail ne passe jamais silencieusement : quelle
 * que soit l'action, la personne doit voir une confirmation. Plutôt que
 * d'ajouter un message à la main dans chaque contrôleur — ce qu'on finirait par
 * oublier quelque part — {@link MailService} dépose ici l'issue de chaque envoi,
 * et {@code GlobalModelAdvice} l'affiche sur la page suivante.
 *
 * Le compteur vit dans la session HTTP, comme le message de changement de
 * droits : il survit ainsi à la redirection qui suit un POST.
 *
 * Hors requête web — le travail hebdomadaire d'alertes, par exemple — il n'y a
 * personne à prévenir : l'enregistrement est simplement ignoré.
 */
@Component
public class MailReceipts {

    static final String ATTRIBUTE = "mailReceipt";

    /** Indices dans le compteur stocké en session. */
    private static final int SENT = 0;
    private static final int SIMULATED = 1;
    private static final int FAILED = 2;

    /** Note l'issue d'un envoi. Sans destinataire : une adresse n'a pas à être révélée. */
    void record(MailService.Outcome outcome) {
        RequestAttributes attributes = RequestContextHolder.getRequestAttributes();
        if (attributes == null) {
            return;
        }
        int[] counters = (int[]) attributes.getAttribute(ATTRIBUTE, RequestAttributes.SCOPE_SESSION);
        if (counters == null) {
            counters = new int[3];
        }
        switch (outcome) {
            case SENT -> counters[SENT]++;
            case SIMULATED -> counters[SIMULATED]++;
            case FAILED -> counters[FAILED]++;
        }
        attributes.setAttribute(ATTRIBUTE, counters, RequestAttributes.SCOPE_SESSION);
    }

    /** Confirmation prête à afficher. {@code failure} vrai si un envoi a échoué. */
    public record Receipt(String message, boolean failure) {
    }

    /**
     * Récupère la confirmation à afficher et remet le compteur à zéro.
     *
     * @return vide si aucun e-mail n'a été envoyé depuis la dernière lecture
     */
    public Optional<Receipt> consume() {
        RequestAttributes attributes = RequestContextHolder.getRequestAttributes();
        if (attributes == null) {
            return Optional.empty();
        }
        int[] counters = (int[]) attributes.getAttribute(ATTRIBUTE, RequestAttributes.SCOPE_SESSION);
        if (counters == null) {
            return Optional.empty();
        }
        attributes.removeAttribute(ATTRIBUTE, RequestAttributes.SCOPE_SESSION);
        String message = compose(counters[SENT], counters[SIMULATED], counters[FAILED]);
        return message == null
                ? Optional.empty()
                : Optional.of(new Receipt(message, counters[FAILED] > 0));
    }

    private String compose(int sent, int simulated, int failed) {
        StringBuilder sb = new StringBuilder();

        if (sent == 1) {
            sb.append("E-mail envoyé.");
        } else if (sent > 1) {
            sb.append(sent).append(" e-mails envoyés.");
        }

        if (simulated > 0) {
            append(sb, simulated == 1
                    ? "L'envoi d'e-mails est désactivé : le message a été écrit dans les journaux du serveur."
                    : "L'envoi d'e-mails est désactivé : " + simulated
                      + " messages ont été écrits dans les journaux du serveur.");
        }

        if (failed > 0) {
            append(sb, failed == 1
                    ? "Attention : un e-mail n'a pas pu être envoyé. Prévenez un administrateur."
                    : "Attention : " + failed + " e-mails n'ont pas pu être envoyés. Prévenez un administrateur.");
        }

        return sb.isEmpty() ? null : sb.toString();
    }

    private void append(StringBuilder sb, String phrase) {
        if (!sb.isEmpty()) {
            sb.append(' ');
        }
        sb.append(phrase);
    }

}
