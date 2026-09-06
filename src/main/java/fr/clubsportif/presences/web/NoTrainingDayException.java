package fr.clubsportif.presences.web;

/**
 * Le groupe n'a aucun jour d'entrainement declare.
 *
 * C'est l'etat d'un groupe cree sans cocher un seul jour. La feuille d'appel n'a
 * alors aucune date a proposer : plutot qu'une erreur technique, l'utilisateur
 * voit une page qui nomme la cause et renvoie vers la fiche du groupe.
 *
 * Meme motif que {@link NoGroupAssignedException} et {@link NoClubYetException} :
 * une situation previsible n'est pas une panne, et une exception traitee en un
 * seul endroit garantit qu'aucun futur ecran ne l'oubliera.
 */
public class NoTrainingDayException extends RuntimeException {

    public NoTrainingDayException(String message) {
        super(message);
    }
}
