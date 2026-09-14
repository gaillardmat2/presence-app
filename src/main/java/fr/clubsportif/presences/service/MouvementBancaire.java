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
 * @param details        le recit de l'operation, quand la banque le met dans une
 *                       seconde colonne. Il complete le libelle a l'affichage et
 *                       n'entre <strong>jamais</strong> dans l'empreinte
 */
public record MouvementBancaire(LocalDate valeur,
                                long centimesSignes,
                                String contrepartie,
                                String iban,
                                String communication,
                                String structuree,
                                String piece,
                                String details) {

    /**
     * Sans piece. Le CODA n'en donne pas : sa reference de mouvement est
     * interne a la banque et ne figure sur aucun justificatif du club.
     */
    public MouvementBancaire(LocalDate valeur, long centimesSignes, String contrepartie,
                             String iban, String communication, String structuree) {
        this(valeur, centimesSignes, contrepartie, iban, communication, structuree, null, null);
    }

    /** Sans recit complementaire. */
    public MouvementBancaire(LocalDate valeur, long centimesSignes, String contrepartie,
                             String iban, String communication, String structuree, String piece) {
        this(valeur, centimesSignes, contrepartie, iban, communication, structuree, piece, null);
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
     *
     * <h2>Cette formule ne se retouche pas a la legere</h2>
     * <p>Elle est un <strong>contrat avec les imports deja faits</strong> :
     * changer ce qui entre dedans rend toutes les empreintes en base
     * etrangeres au fichier, et le meme extrait reimporte cree alors une
     * seconde fois chacune de ses lignes. C'est arrive une fois, en passant de
     * la date valeur a la date comptable. D'ou {@code details}, qui enrichit
     * l'affichage sans figurer ici : le texte montre peut evoluer, la cle
     * ne bouge pas.</p>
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
