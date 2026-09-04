package fr.clubsportif.presences.web;

/**
 * Le moniteur connecte n'est rattache a aucun groupe.
 *
 * Levee par les ecrans qui n'ont aucun sens sans groupe. Elle est traitee en un
 * seul endroit, {@link GlobalErrorAdvice}, qui affiche la page d'explication et
 * le bouton de demande de rattachement — plutot qu'une erreur technique.
 *
 * Le fait que ce soit une exception, et non un retour de methode, est
 * deliberé : les controleurs la levent depuis des methodes utilitaires
 * profondes, et aucun futur ecran ne peut oublier de traiter le cas.
 */
public class NoGroupAssignedException extends RuntimeException {

    public NoGroupAssignedException(String message) {
        super(message);
    }
}
