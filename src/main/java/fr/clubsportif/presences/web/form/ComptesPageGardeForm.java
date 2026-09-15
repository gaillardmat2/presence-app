package fr.clubsportif.presences.web.form;

import fr.clubsportif.presences.domain.Club;
import lombok.Getter;
import lombok.Setter;

/**
 * Les elements personnalisables de la page de garde des comptes — tout, sauf
 * le numero d'entreprise, qui reste une donnee d'identification tenue sur la
 * fiche du club et non un reglage de mise en forme de ce document en
 * particulier.
 *
 * <p>Soumis depuis un panneau ouvert directement sur l'ecran Comptes : la
 * personne voit le document qu'elle personnalise, pas un formulaire
 * d'administration a part.</p>
 */
@Getter
@Setter
public class ComptesPageGardeForm {

    private Long clubId;
    private int annee;

    private String intitule;
    private String adresse;
    private String titre;
    private String mentionLibre;

    public static ComptesPageGardeForm of(Club club, int annee) {
        ComptesPageGardeForm form = new ComptesPageGardeForm();
        form.setClubId(club.getId());
        form.setAnnee(annee);
        form.setIntitule(club.getComptesIntitule());
        form.setAdresse(club.getComptesAdresse());
        form.setTitre(club.getComptesTitre());
        form.setMentionLibre(club.getComptesMentionLibre());
        return form;
    }
}
