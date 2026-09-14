package fr.clubsportif.presences.service;

import java.time.LocalDate;

/**
 * Une ligne d'extrait, telle qu'un lecteur la rend — avant tout stockage.
 *
 * <p>Le CODA et le CSV n'ont rien en commun dans leur forme, et tout dans leur
 * contenu. Ce type est ce qu'ils ont en commun : ce qui est necessaire pour
 * inscrire une ligne, et suffisant pour la rapprocher.</p>
 *
 * @param valeur         date valeur
 * @param centimesSignes positif quand l'argent entre
 * @param contrepartie   le nom d'en face, quand la banque le donne
 * @param iban           l'IBAN d'en face, quand la banque le donne
 * @param communication  la communication libre
 * @param structuree     la communication structuree, chiffres seuls
 * @param piece          la reference de piece portee par le fichier, quand il y
 *                       en a une : c'est la colonne « Pièce » du livre
 */
public record MouvementBancaire(LocalDate valeur,
                                long centimesSignes,
                                String contrepartie,
                                String iban,
                                String communication,
                                String structuree,
                                String piece) {

    /**
     * Sans piece. Le CODA n'en donne pas : sa reference de mouvement est
     * interne a la banque et ne figure sur aucun justificatif du club.
     */
    public MouvementBancaire(LocalDate valeur, long centimesSignes, String contrepartie,
                             String iban, String communication, String structuree) {
        this(valeur, centimesSignes, contrepartie, iban, communication, structuree, null);
    }

    /**
     * L'empreinte qui identifie la ligne, pour qu'un extrait importe deux fois
     * ne cree pas deux fois les memes mouvements.
     *
     * <p>Aucune banque ne garantit un identifiant stable d'un export a l'autre.
     * On le fabrique donc a partir de ce qui, ensemble, ne se repete pas : la
     * date, le montant, la contrepartie et la communication. Deux vrais
     * paiements identiques le meme jour au meme beneficiaire avec la meme
     * communication existent — c'est rare, et la consequence est qu'on n'en
     * garde qu'un. Le contraire, importer deux fois toute une annee sans s'en
     * apercevoir, serait bien pire.</p>
     */
    public String empreinte() {
        String brut = valeur + "|" + centimesSignes + "|"
                + normaliser(iban) + "|" + normaliser(contrepartie) + "|"
                + normaliser(structuree != null ? structuree : communication);
        return brut.length() <= 120 ? brut : brut.substring(0, 40) + Integer.toHexString(brut.hashCode())
                + brut.substring(brut.length() - 40);
    }

    private String normaliser(String valeur) {
        if (valeur == null) {
            return "";
        }
        return valeur.toUpperCase(java.util.Locale.ROOT).replaceAll("[^A-Z0-9]", "");
    }
}
