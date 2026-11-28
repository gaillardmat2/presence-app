package fr.clubsportif.presences.web.form;

import fr.clubsportif.presences.domain.Club;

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

    // ----------------------------------------------------------- accesseurs

    public Long getClubId() {
        return clubId;
    }

    public void setClubId(Long clubId) {
        this.clubId = clubId;
    }

    public int getAnnee() {
        return annee;
    }

    public void setAnnee(int annee) {
        this.annee = annee;
    }

    public String getIntitule() {
        return intitule;
    }

    public void setIntitule(String intitule) {
        this.intitule = intitule;
    }

    public String getAdresse() {
        return adresse;
    }

    public void setAdresse(String adresse) {
        this.adresse = adresse;
    }

    public String getTitre() {
        return titre;
    }

    public void setTitre(String titre) {
        this.titre = titre;
    }

    public String getMentionLibre() {
        return mentionLibre;
    }

    public void setMentionLibre(String mentionLibre) {
        this.mentionLibre = mentionLibre;
    }
}
