package fr.clubsportif.presences.web;

import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Duration;
import java.time.Instant;

/**
 * Un point d'appel minuscule, pour le reveil automatique.
 *
 * <h2>A quoi il sert</h2>
 * Le plan gratuit de Render endort l'instance apres un quart d'heure sans
 * visite ; la visite suivante attend une cinquantaine de secondes le temps que
 * le conteneur redemarre. Un appel regulier venu de l'exterieur — le workflow
 * {@code .github/workflows/reveil.yml} — evite cette attente aux heures ou le
 * club se sert de l'application.
 *
 * <h2>Pourquoi pas /login</h2>
 * {@code /login} aurait fait l'affaire, et sert deja de <em>health check</em> a
 * Render. Mais il rend une page complete, avec ses gabarits et ses ressources,
 * et surtout il ne dit rien. Ici la reponse tient en deux mots et porte
 * l'information qui manquait : <strong>depuis combien de secondes
 * l'application tourne</strong>. Une valeur basse dans le journal du workflow
 * signifie que l'instance dormait et vient d'etre reveillee — c'est la seule
 * facon honnete de « detecter l'extinction » : on ne la constate qu'apres coup,
 * de l'exterieur.
 *
 * <h2>Aucun acces a la base</h2>
 * Volontairement : cet appel revient toutes les dix minutes pendant des heures.
 * Le faire passer par PostgreSQL userait une connexion du pool (regle a 5) pour
 * ne rien apprendre, et ferait dependre le reveil de la sante de la base. Ce
 * que cet endpoint affirme est donc precis et limite : <em>le serveur web
 * repond</em>. Ni plus, ni moins.
 *
 * <p>Il est ouvert sans authentification, comme {@code /login} : il ne divulgue
 * qu'une duree.</p>
 */
@RestController
public class SanteController {

    /**
     * Fixe au chargement de la classe, donc au demarrage de l'application :
     * l'ecart avec « maintenant » est l'age de l'instance.
     */
    private static final Instant DEMARRAGE = Instant.now();

    @GetMapping(value = "/sante", produces = MediaType.TEXT_PLAIN_VALUE)
    public String sante() {
        return "ok " + Duration.between(DEMARRAGE, Instant.now()).toSeconds();
    }
}
