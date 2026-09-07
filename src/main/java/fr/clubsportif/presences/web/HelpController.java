package fr.clubsportif.presences.web;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

/**
 * La documentation, depuis l'application.
 *
 * <h2>Pourquoi elle est servie ici et pas ailleurs</h2>
 * Les deux documents existaient en fichiers, a s'echanger par courriel ou a
 * retrouver dans un lien recu un jour. Autant dire qu'ils n'etaient lus que par
 * ceux qui savaient deja ou chercher. Embarques dans l'application et atteints
 * depuis la barre du haut, ils sont a une seule distance de clic de la question
 * qui les rend utiles — celle qu'on se pose en plein appel.
 *
 * <p>Les fichiers eux-memes sont des ressources statiques : le pom recopie
 * {@code docs/} dans {@code static/docs} a la compilation, et Spring les sert
 * sur {@code /docs/...}. Cette page ne fait que les presenter — c'est elle qui
 * dit lequel des deux ouvrir, ce qu'un repertoire de fichiers ne dit pas.</p>
 */
@Controller
public class HelpController {

    @GetMapping("/aide")
    public String aide() {
        return "aide";
    }
}
