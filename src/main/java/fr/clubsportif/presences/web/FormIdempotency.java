package fr.clubsportif.presences.web;

import jakarta.servlet.http.HttpSession;

import java.security.SecureRandom;
import java.util.Base64;
import java.util.HashSet;
import java.util.Set;

/**
 * Jetons a usage unique pour les formulaires qui creent une ligne.
 *
 * <p>Un double-clic sur « Envoyer » envoie deux POST. Sans garde, le second
 * cree une seconde ligne. Le jeton est pose a l'ouverture du formulaire et
 * consomme a la premiere reussite : le second POST retrouve un jeton deja
 * utilise et n'ecrit rien.</p>
 */
public final class FormIdempotency {

    private static final SecureRandom ALEA = new SecureRandom();
    private static final String PREFIXE = "idempotency:";

    private FormIdempotency() {
    }

    /** Cree un jeton et le retient en session jusqu'a consommation. */
    public static String emettre(HttpSession session, String portee) {
        String jeton = nouveau();
        jetons(session, portee).add(jeton);
        return jeton;
    }

    /**
     * Consomme le jeton s'il est encore valide.
     *
     * @return {@code true} si c'est la premiere utilisation, {@code false} sinon
     */
    public static boolean consommer(HttpSession session, String portee, String jeton) {
        if (jeton == null || jeton.isBlank()) {
            return false;
        }
        return jetons(session, portee).remove(jeton);
    }

    /**
     * Remet un jeton apres un echec de validation, pour que la personne puisse
     * renvoyer le meme formulaire sans etre renvoyee a « deja enregistre ».
     */
    public static void remettre(HttpSession session, String portee, String jeton) {
        if (jeton == null || jeton.isBlank()) {
            return;
        }
        jetons(session, portee).add(jeton);
    }

    @SuppressWarnings("unchecked")
    private static Set<String> jetons(HttpSession session, String portee) {
        String cle = PREFIXE + portee;
        Object actuel = session.getAttribute(cle);
        if (actuel instanceof Set<?> ensemble) {
            return (Set<String>) ensemble;
        }
        Set<String> neufs = new HashSet<>();
        session.setAttribute(cle, neufs);
        return neufs;
    }

    private static String nouveau() {
        byte[] octets = new byte[18];
        ALEA.nextBytes(octets);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(octets);
    }
}
