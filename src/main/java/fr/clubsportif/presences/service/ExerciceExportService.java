package fr.clubsportif.presences.service;

import fr.clubsportif.presences.domain.CashDirection;
import fr.clubsportif.presences.domain.CashEntry;
import fr.clubsportif.presences.domain.Club;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * L'exercice comptable en classeur : ce qu'on sort pour le tresorier, le
 * verificateur aux comptes ou l'assemblee generale.
 *
 * <h2>Trois onglets, trois lectures</h2>
 * <strong>Etat annuel</strong> reprend les rubriques du modele legal, dans leur
 * ordre, rubriques a zero comprises : c'est la forme qu'attend le greffe, et
 * une rubrique absente se lirait comme un oubli plutot que comme un zero.
 * <strong>Livre</strong> donne chaque ligne, dans l'ordre d'inscription — c'est
 * lui qui justifie un total conteste. <strong>Banque</strong> donne les
 * mouvements importes, pour confronter le livre au compte.
 *
 * <h2>Chaque montant est un nombre</h2>
 * Pas un texte. Un classeur ou les montants sont des chaines ne s'additionne
 * pas, et le premier geste du destinataire est justement d'additionner.
 */
@Service
public class ExerciceExportService {

    private final CashBookService livre;

    public ExerciceExportService(CashBookService livre) {
        this.livre = livre;
    }

    public String nomDeFichier(Club club, int annee) {
        String nom = club == null || club.getName() == null ? "club" : club.getName();
        return "comptabilite-" + XlsxWriter.nettoyerNom(nom).toLowerCase(java.util.Locale.ROOT)
                .replace(' ', '-') + "-" + annee + ".xlsx";
    }

    public byte[] classeur(Club club,
                           int annee,
                           List<CashEntry> mouvements,
                           List<fr.clubsportif.presences.domain.BankTransaction> banque,
                           OpeningBalanceService.Soldes soldes) {

        XlsxWriter classeur = new XlsxWriter();
        etatAnnuel(classeur, club, annee, mouvements, soldes);
        livre(classeur, mouvements);
        banque(classeur, banque);
        return classeur.enOctets();
    }

    // -------------------------------------------------------- etat annuel

    private void etatAnnuel(XlsxWriter classeur, Club club, int annee, List<CashEntry> mouvements,
                            OpeningBalanceService.Soldes soldes) {
        XlsxWriter.Feuille feuille = classeur.feuille("Etat annuel")
                .impression(XlsxWriter.Impression.a4Portrait())
                .sansEnteteEnPremiereLigne()
                .largeurs(38, 16, 16, 16);

        feuille.ligne(XlsxWriter.Cell.gras("Etat des recettes et depenses"));
        feuille.ligne(XlsxWriter.Cell.texte(club == null ? "" : club.getDisplayName()));
        feuille.ligne(XlsxWriter.Cell.texte("Exercice " + annee + " (annee civile)"));
        feuille.ligneVide();

        CashBookService.Totaux totaux = livre.totaux(mouvements);

        // Rubrique legale en gras, detail en dessous : le classeur doit dire la
        // meme chose que la feuille a l'ecran, sinon les deux se contredisent
        // devant l'assemblee.
        feuille.ligne(XlsxWriter.Cell.gras("RECETTES"), XlsxWriter.Cell.gras("EUR"));
        for (CashBookService.Rubrique rubrique : livre.parRubriqueDetaillee(mouvements, CashDirection.RECETTE)) {
            feuille.ligne(XlsxWriter.Cell.gras(rubrique.libelle()),
                    XlsxWriter.Cell.decimal(euros(rubrique.cents())));
            for (CashBookService.Ligne detail : rubrique.details()) {
                feuille.ligne(XlsxWriter.Cell.texte("    " + detail.libelle()),
                        XlsxWriter.Cell.decimal(euros(detail.cents())));
            }
        }
        feuille.ligne(XlsxWriter.Cell.gras("Total des recettes"),
                XlsxWriter.Cell.decimal(euros(totaux.recettes())));
        feuille.ligneVide();

        feuille.ligne(XlsxWriter.Cell.gras("DEPENSES"), XlsxWriter.Cell.gras("EUR"));
        for (CashBookService.Rubrique rubrique : livre.parRubriqueDetaillee(mouvements, CashDirection.DEPENSE)) {
            feuille.ligne(XlsxWriter.Cell.gras(rubrique.libelle()),
                    XlsxWriter.Cell.decimal(euros(rubrique.cents())));
            for (CashBookService.Ligne detail : rubrique.details()) {
                feuille.ligne(XlsxWriter.Cell.texte("    " + detail.libelle()),
                        XlsxWriter.Cell.decimal(euros(detail.cents())));
            }
        }
        feuille.ligne(XlsxWriter.Cell.gras("Total des depenses"),
                XlsxWriter.Cell.decimal(euros(totaux.depenses())));
        feuille.ligneVide();

        feuille.ligne(XlsxWriter.Cell.gras("Resultat de l'exercice"),
                XlsxWriter.Cell.decimal(euros(totaux.solde())));
        feuille.ligneVide();

        // Ouverture, mouvements, cloture. Les trois colonnes, et pas seulement
        // les mouvements : un solde qui n'en est pas se lit quand meme comme un
        // solde par celui qui recoit le fichier.
        feuille.ligne(XlsxWriter.Cell.gras("TRESORERIE"),
                XlsxWriter.Cell.gras("1er janvier"),
                XlsxWriter.Cell.gras("Mouvements"),
                XlsxWriter.Cell.gras("Solde"));
        feuille.ligne(XlsxWriter.Cell.texte("Compte bancaire"),
                XlsxWriter.Cell.decimal(euros(soldes.ouvertureBanque())),
                XlsxWriter.Cell.decimal(euros(soldes.mouvementsBanque())),
                XlsxWriter.Cell.decimal(euros(soldes.clotureBanque())));
        feuille.ligne(XlsxWriter.Cell.texte("Caisse"),
                XlsxWriter.Cell.decimal(euros(soldes.ouvertureCaisse())),
                XlsxWriter.Cell.decimal(euros(soldes.mouvementsCaisse())),
                XlsxWriter.Cell.decimal(euros(soldes.clotureCaisse())));
        feuille.ligne(XlsxWriter.Cell.gras("Total"),
                XlsxWriter.Cell.decimal(euros(soldes.ouvertureTotal())),
                XlsxWriter.Cell.decimal(euros(soldes.mouvementsTotal())),
                XlsxWriter.Cell.decimal(euros(soldes.clotureTotal())));
        feuille.ligneVide();

        feuille.ligne(XlsxWriter.Cell.texte(soldes.ouvertureSaisie()
                ? "Comptabilite simplifiee. Le solde d'ouverture au 1er janvier a ete saisi : "
                        + "la colonne Solde est donc un solde reel, arrete au dernier mouvement "
                        + "inscrit."
                : "Comptabilite simplifiee. AUCUN solde d'ouverture n'a ete saisi pour cet "
                        + "exercice : la colonne Solde ne vaut que les MOUVEMENTS de l'annee, et "
                        + "non ce que le club possede."));
    }

    // -------------------------------------------------------------- comptes

    public String nomDeFichierComptes(Club club, int annee) {
        String nom = club == null || club.getName() == null ? "club" : club.getName();
        return "comptes-" + XlsxWriter.nettoyerNom(nom).toLowerCase(java.util.Locale.ROOT)
                .replace(' ', '-') + "-" + annee + ".xlsx";
    }

    /**
     * Les comptes de l'annee, cote a cote comme sur l'ecran et sur le PDF
     * imprime — pas l'etat legal par rubrique, qui a son propre classeur (voir
     * {@link #classeur}). La page de garde vient en tete de la meme feuille :
     * un classeur n'a pas de pages, mais il doit tout de meme dire de quoi il
     * parle avant le tableau.
     *
     * <p>Intitule, adresse, titre et mention libre sont ceux personnalises
     * depuis l'ecran Comptes (voir {@link Club#getComptesIntituleEffectif()}
     * et {@link Club#getComptesTitreEffectif()}) ; le numero d'entreprise,
     * lui, vient de la fiche du club — une donnee d'identification, pas un
     * reglage de mise en forme de ce classeur en particulier.</p>
     */
    public byte[] classeurComptes(Club club,
                                  int annee,
                                  List<CashBookService.Ligne> recettes,
                                  List<CashBookService.Ligne> depenses,
                                  CashBookService.Totaux totaux,
                                  OpeningBalanceService.Soldes soldes) {

        XlsxWriter classeur = new XlsxWriter();
        String titreOnglet = (club == null ? "Comptes" : club.getComptesTitreEffectif()) + " " + annee;
        XlsxWriter.Feuille feuille = classeur.feuille(titreOnglet)
                .impression(XlsxWriter.Impression.a4Portrait())
                .sansEnteteEnPremiereLigne()
                .largeurs(30, 14, 4, 30, 14);

        feuille.ligne(XlsxWriter.Cell.gras(club == null ? "" : club.getComptesIntituleEffectif()));
        if (club != null && !isBlank(club.getComptesAdresse())) {
            feuille.ligne(XlsxWriter.Cell.texte(club.getComptesAdresse()));
        }
        if (club != null && !isBlank(club.getNumeroEntreprise())) {
            feuille.ligne(XlsxWriter.Cell.texte("Numéro d'entreprise : " + club.getNumeroEntreprise()));
        }
        feuille.ligne(XlsxWriter.Cell.gras(titreOnglet));
        if (club != null && !isBlank(club.getComptesMentionLibre())) {
            feuille.ligne(XlsxWriter.Cell.texte(club.getComptesMentionLibre()));
        }
        feuille.ligneVide();

        feuille.ligne(XlsxWriter.Cell.entete("Recettes"), XlsxWriter.Cell.entete(""),
                XlsxWriter.Cell.vide(),
                XlsxWriter.Cell.entete("Dépenses"), XlsxWriter.Cell.entete(""));

        // Cote a cote sur les memes lignes, comme sur la feuille papier : la
        // colonne C reste vide, elle joue le role du filet entre les deux
        // colonnes a l'ecran.
        int lignes = Math.max(recettes.size(), depenses.size());
        for (int i = 0; i < lignes; i++) {
            CashBookService.Ligne recette = i < recettes.size() ? recettes.get(i) : null;
            CashBookService.Ligne depense = i < depenses.size() ? depenses.get(i) : null;
            feuille.ligne(
                    recette == null ? XlsxWriter.Cell.vide() : XlsxWriter.Cell.texte(recette.libelle()),
                    recette == null ? XlsxWriter.Cell.vide() : XlsxWriter.Cell.decimal(euros(recette.cents())),
                    XlsxWriter.Cell.vide(),
                    depense == null ? XlsxWriter.Cell.vide() : XlsxWriter.Cell.texte(depense.libelle()),
                    // Negatif comme a l'ecran : c'est le sens qui porte le signe pour
                    // chaque ligne, le total en dessous reste une grandeur positive.
                    depense == null ? XlsxWriter.Cell.vide() : XlsxWriter.Cell.decimal(-euros(depense.cents())));
        }
        feuille.ligneVide();

        // Le meme total general des deux cotes, calcule une seule fois : voir
        // le commentaire du controleur sur pourquoi il n'y en a qu'un calcul.
        long totalGeneral = totaux.recettes() + soldes.ouvertureTotal();

        feuille.ligne(XlsxWriter.Cell.gras("Total recettes"), XlsxWriter.Cell.decimal(euros(totaux.recettes())),
                XlsxWriter.Cell.vide(),
                XlsxWriter.Cell.gras("Total dépenses"), XlsxWriter.Cell.decimal(euros(totaux.depenses())));
        feuille.ligne(
                XlsxWriter.Cell.texte("Disponible au 01/01/" + annee),
                XlsxWriter.Cell.decimal(euros(soldes.ouvertureTotal())),
                XlsxWriter.Cell.vide(),
                XlsxWriter.Cell.texte("Disponible au 31/12/" + annee),
                XlsxWriter.Cell.decimal(euros(soldes.clotureTotal())));
        feuille.ligne(XlsxWriter.Cell.gras("Total général"), XlsxWriter.Cell.decimal(euros(totalGeneral)),
                XlsxWriter.Cell.vide(),
                XlsxWriter.Cell.gras("Total général"), XlsxWriter.Cell.decimal(euros(totalGeneral)));

        return classeur.enOctets();
    }

    // --------------------------------------------------------------- livre

    private void livre(XlsxWriter classeur, List<CashEntry> mouvements) {
        XlsxWriter.Feuille feuille = classeur.feuille("Livre")
                .impression(XlsxWriter.Impression.a4Paysage())
                .largeurs(11, 34, 24, 16, 10, 18, 22, 12, 12)
                .entete("Date", "Libelle", "Rubrique", "Contrepartie", "Moyen",
                        "Piece", "Communication structuree", "Recette", "Depense");

        for (CashEntry mouvement : mouvements) {
            boolean recette = mouvement.getDirection() == CashDirection.RECETTE;
            feuille.ligne(
                    XlsxWriter.Cell.date(mouvement.getEntryDate()),
                    XlsxWriter.Cell.texte(mouvement.getLabel()),
                    XlsxWriter.Cell.texte(mouvement.getCategory() == null
                            ? "" : mouvement.getCategory().getLabel()),
                    XlsxWriter.Cell.texte(mouvement.getCounterpartyName()),
                    XlsxWriter.Cell.texte(mouvement.getPaymentMethod() == null
                            ? "" : mouvement.getPaymentMethod().getLabel()),
                    XlsxWriter.Cell.texte(mouvement.getDocumentRef()),
                    XlsxWriter.Cell.texte(mouvement.getStructuredReference()),
                    recette ? XlsxWriter.Cell.decimal(euros(mouvement.getAmountCents())) : XlsxWriter.Cell.vide(),
                    recette ? XlsxWriter.Cell.vide() : XlsxWriter.Cell.decimal(euros(mouvement.getAmountCents())));
        }

        if (!mouvements.isEmpty()) {
            CashBookService.Totaux totaux = livre.totaux(mouvements);
            feuille.ligneVide();
            feuille.ligne(XlsxWriter.Cell.vide(), XlsxWriter.Cell.gras("Totaux"),
                    XlsxWriter.Cell.vide(), XlsxWriter.Cell.vide(), XlsxWriter.Cell.vide(),
                    XlsxWriter.Cell.vide(), XlsxWriter.Cell.vide(),
                    XlsxWriter.Cell.decimal(euros(totaux.recettes())),
                    XlsxWriter.Cell.decimal(euros(totaux.depenses())));
        }
    }

    // -------------------------------------------------------------- banque

    private void banque(XlsxWriter classeur, List<fr.clubsportif.presences.domain.BankTransaction> lignes) {
        XlsxWriter.Feuille feuille = classeur.feuille("Banque")
                .impression(XlsxWriter.Impression.a4Paysage())
                .largeurs(11, 14, 26, 24, 34, 22, 24)
                .entete("Date valeur", "Montant", "Contrepartie", "IBAN",
                        "Communication", "Communication structuree", "Rapproche avec");

        for (fr.clubsportif.presences.domain.BankTransaction ligne : lignes) {
            feuille.ligne(
                    XlsxWriter.Cell.date(ligne.getValueDate()),
                    XlsxWriter.Cell.decimal(euros(ligne.getAmountCents())),
                    XlsxWriter.Cell.texte(ligne.getCounterpartyName()),
                    XlsxWriter.Cell.texte(ligne.getCounterpartyIban()),
                    XlsxWriter.Cell.texte(ligne.getCommunication()),
                    XlsxWriter.Cell.texte(ligne.getStructuredReference()),
                    XlsxWriter.Cell.texte(ligne.getMatchedEntry() == null
                            ? "" : ligne.getMatchedEntry().getLabel()));
        }

        if (lignes.isEmpty()) {
            feuille.ligne(XlsxWriter.Cell.texte("Aucun extrait importe pour cet exercice."));
        }
    }

    /** Les centimes en euros, pour un classeur : un nombre, jamais un texte. */
    private double euros(long centimes) {
        return centimes / 100.0;
    }

    private boolean isBlank(String valeur) {
        return valeur == null || valeur.isBlank();
    }
}
