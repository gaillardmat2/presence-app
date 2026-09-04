package fr.clubsportif.presences.web;

/**
 * Aucun club n'existe encore en base.
 *
 * C'est l'etat d'une base neuve, et celui d'une base qui vient d'etre remise a
 * zero : la situation est normale, et sa suite evidente — creer le premier club.
 * Les ecrans d'administration qui ont besoin d'un club courant la levent, et
 * {@link GlobalErrorAdvice} redirige vers la liste des clubs plutot que
 * d'afficher un 404 technique.
 *
 * Comme {@link NoGroupAssignedException}, c'est une exception et non un retour
 * de methode, pour que le cas soit traite en un seul endroit et qu'aucun futur
 * ecran ne puisse l'oublier.
 */
public class NoClubYetException extends RuntimeException {

    public NoClubYetException(String message) {
        super(message);
    }
}
