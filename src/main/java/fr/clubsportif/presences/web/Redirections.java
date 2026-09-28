package fr.clubsportif.presences.web;

import jakarta.servlet.http.HttpServletRequest;

import java.net.URI;

/**
 * La regle de securite des parametres de retour, ecrite une seule fois.
 *
 * <h2>Pourquoi une classe pour une ligne</h2>
 * Plusieurs ecrans acceptent un parametre {@code retour} pour ramener l'utilisateur
 * la ou il etait : la fiche eleve apres un grade, la cloche apres une alerte, la
 * bascule de club, la bascule de module. Chacun portait sa propre copie du meme
 * test. Quatre copies d'une regle de securite, c'est la garantie qu'un correctif
 * n'en atteindra que trois.
 *
 * <h2>Ce que le test laissait passer</h2>
 * Il s'ecrivait {@code retour.startsWith("/") && !retour.startsWith("//")}. Le
 * double slash etait bien refuse — c'est une URL <em>protocole-relatif</em>, donc
 * externe. Mais {@code /\evil.example} passait : les navigateurs normalisent
 * l'antislash en barre oblique dans une URL, et {@code Location: /\evil.example}
 * est resolu comme {@code //evil.example}. L'application servait alors de
 * tremplin vers un site tiers, en pretant son adresse a une page de connexion
 * contrefaite — la seule chose que l'utilisateur regarde avant de taper son mot
 * de passe.
 *
 * <p>Les deux-points sont refuses avec : ils ouvrent un schema
 * ({@code javascript:}, {@code data:}) et n'ont rien a faire au debut d'un
 * chemin interne.</p>
 *
 * <h2>Apres un enregistrement</h2>
 * On revient sur la page qui contenait le formulaire : champ cache
 * {@code retour} s'il est interne, sinon Referer s'il pointe vers l'application,
 * sinon le repli fourni par le controleur (souvent la fiche qu'on vient
 * d'editer).
 */
public final class Redirections {

    private Redirections() {
    }

    /** Ce chemin reste-t-il a l'interieur de l'application ? */
    public static boolean interne(String cible) {
        if (cible == null || !cible.startsWith("/") || cible.startsWith("//")) {
            return false;
        }
        return cible.indexOf('\\') < 0 && cible.indexOf(':') < 0;
    }

    /** Le chemin s'il est interne, sinon le repli. */
    public static String interneOu(String cible, String repli) {
        return interne(cible) ? cible : repli;
    }

    /**
     * Redirection Post-Redirect-Get vers la page d'origine du formulaire.
     *
     * @param request la requete POST
     * @param repli   destination si ni {@code retour} ni Referer ne conviennent
     * @return une chaine {@code redirect:...}
     */
    public static String apresEnregistrement(HttpServletRequest request, String repli) {
        String cible = null;
        if (request != null) {
            cible = request.getParameter("retour");
            if (!interne(cible)) {
                cible = cheminReferer(request);
            }
        }
        return "redirect:" + interneOu(cible, repli);
    }

    /**
     * Chemin relatif tire du Referer, uniquement s'il reste dans l'application.
     */
    public static String cheminReferer(HttpServletRequest request) {
        if (request == null) {
            return null;
        }
        String referer = request.getHeader("Referer");
        if (referer == null || referer.isBlank()) {
            return null;
        }
        try {
            URI uri = URI.create(referer);
            String path = uri.getRawPath();
            if (path == null || path.isBlank()) {
                return null;
            }
            String contexte = request.getContextPath();
            if (contexte != null && !contexte.isEmpty()) {
                if (!path.startsWith(contexte)) {
                    return null;
                }
                path = path.substring(contexte.length());
                if (path.isEmpty()) {
                    path = "/";
                }
            }
            String query = uri.getRawQuery();
            String cible = query == null || query.isBlank() ? path : path + "?" + query;
            return interne(cible) ? cible : null;
        } catch (IllegalArgumentException e) {
            return null;
        }
    }
}
