package fr.clubsportif.presences.service;

import fr.clubsportif.presences.domain.BankCsvMapping;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Le lecteur de CSV bancaire, sur les formes qu'on rencontre reellement.
 *
 * <p>Un CSV n'est pas normalise : ce test tient lieu de specification. Chaque
 * cas correspond a une facon dont une banque ecrit ce que la precedente ecrit
 * autrement — separateur, langue des en-tetes, ecriture des montants.</p>
 */
class BankCsvParserTest {

    private final BankCsvParser parser = new BankCsvParser();

    @Test
    void un_export_belge_avec_point_virgule_et_virgule_decimale() {
        String csv = """
                Date valeur;Montant;Contrepartie;Compte contrepartie;Communication
                14/03/2026;-12,55;"AG INSURANCE SA";BE68 5390 0754 7034;"Facture; tapis"
                01/09/2026;1.250,00;Dupont Jean;BE62510007547061;+++123/4567/89012+++
                """;

        List<MouvementBancaire> lignes = parser.lire(csv);

        assertEquals(2, lignes.size());
        assertEquals(-1255L, lignes.get(0).centimesSignes(), "une depense est negative");
        assertEquals(LocalDate.of(2026, 3, 14), lignes.get(0).valeur());
        assertEquals("AG INSURANCE SA", lignes.get(0).contrepartie());
        assertEquals("BE68539007547034", lignes.get(0).iban(), "l'IBAN est nettoye de ses espaces");
        assertEquals("Facture; tapis", lignes.get(0).communication(),
                "un separateur entre guillemets ne coupe pas la cellule");
        assertEquals(125000L, lignes.get(1).centimesSignes(), "1.250,00 vaut 125000 centimes");
        assertEquals("123456789012", lignes.get(1).structuree(),
                "la communication structuree est reconnue dans la communication libre");
    }

    @Test
    void un_export_anglais_avec_virgule_et_point_decimal() {
        String csv = """
                Date,Amount,Counterparty,IBAN,Details
                2026-03-14,1234.56,ACME,BE68539007547034,Invoice 42
                """;

        MouvementBancaire ligne = parser.lire(csv).get(0);

        assertEquals(123456L, ligne.centimesSignes());
        assertEquals(LocalDate.of(2026, 3, 14), ligne.valeur());
        assertEquals("Invoice 42", ligne.communication());
    }

    @Test
    void une_ligne_de_total_en_fin_de_fichier_est_ignoree_et_non_fatale() {
        String csv = """
                Date valeur;Montant
                14/03/2026;-12,55
                TOTAL;
                """;

        assertEquals(1, parser.lire(csv).size(),
                "une ligne sans date ni montant exploitables est sautee, pas fatale");
    }

    @Test
    void des_colonnes_non_reconnues_sont_refusees_en_nommant_ce_qui_a_ete_lu() {
        BankCsvParser.CsvException erreur = assertThrows(BankCsvParser.CsvException.class,
                () -> parser.lire("Colonne A;Colonne B\n1;2\n"));

        // Le message doit permettre d'ajouter le synonyme manquant, pas
        // seulement de constater l'echec.
        assertTrue(erreur.getMessage().contains("Colonne A"),
                "le message doit citer les en-tetes vus : " + erreur.getMessage());
    }

    // ------------------------------------------------- reglage des colonnes

    /**
     * Le cas qui a motive le reglage : un preambule avant l'en-tete, des
     * colonnes qui ne portent aucun nom reconnaissable, et le montant separe en
     * deux colonnes debit / credit. La reconnaissance automatique n'a aucune
     * chance ; le reglage, lui, lit tout.
     */
    private static final String EXPORT_RECALCITRANT = """
            Compte : BE68 5390 0754 7034
            Periode : 01/01/2026 - 31/12/2026
            Jour;Sortie;Entree;Qui;Motif
            14/03/2026;12,55;;AG INSURANCE;Assurance RC
            01/09/2026;;250,00;Dupont Jean;Cotisation
            """;

    private static BankCsvMapping reglage() {
        BankCsvMapping reglage = new BankCsvMapping();
        reglage.setHeaderLine(3);
        reglage.setSeparator(";");
        reglage.setDateFormat("dd/MM/yyyy");
        reglage.setColDate(0);
        reglage.setColDebit(1);
        reglage.setColCredit(2);
        reglage.setColCounterparty(3);
        reglage.setColCommunication(4);
        return reglage;
    }

    @Test
    void un_reglage_saute_le_preambule_et_lit_des_colonnes_sans_nom_reconnaissable() {
        List<MouvementBancaire> lignes = parser.lire(EXPORT_RECALCITRANT, reglage());

        assertEquals(2, lignes.size());
        assertEquals(LocalDate.of(2026, 3, 14), lignes.get(0).valeur());
        assertEquals("AG INSURANCE", lignes.get(0).contrepartie());
        assertEquals("Assurance RC", lignes.get(0).communication());
    }

    @Test
    void une_colonne_debit_devient_negative_meme_ecrite_sans_signe() {
        List<MouvementBancaire> lignes = parser.lire(EXPORT_RECALCITRANT, reglage());

        // C'est la colonne qui porte le sens. Recopier « 12,55 » tel quel
        // ferait entrer une depense comme une recette.
        assertEquals(-1255L, lignes.get(0).centimesSignes(), "la colonne Sortie est une depense");
        assertEquals(25000L, lignes.get(1).centimesSignes(), "la colonne Entree est une recette");
    }

    @Test
    void sans_reglage_le_meme_fichier_est_refuse_et_le_dit() {
        // La reconnaissance automatique ne peut rien : l'en-tete lu est la
        // premiere ligne du preambule. Le message doit le montrer, c'est ce qui
        // conduit a regler les colonnes.
        assertThrows(BankCsvParser.CsvException.class, () -> parser.lire(EXPORT_RECALCITRANT));
    }

    @Test
    void l_apercu_rend_les_entetes_et_quelques_lignes_sans_rien_importer() {
        BankCsvParser.Apercu apercu = parser.analyser(EXPORT_RECALCITRANT, reglage());

        assertEquals(5, apercu.entetes().size());
        assertEquals("Jour", apercu.entetes().get(0));
        assertEquals("Motif", apercu.entetes().get(4));
        assertEquals(2, apercu.exemples().size(), "les lignes d'exemple, pas tout le fichier");
        assertEquals("AG INSURANCE", apercu.exemples().get(0).get(3));
    }

    @Test
    void un_reglage_incomplet_ne_sert_pas_de_reglage() {
        BankCsvMapping vide = new BankCsvMapping();
        assertFalse(vide.isUtilisable(), "sans date ni montant, un reglage ne sait rien lire");

        BankCsvMapping datesSeules = new BankCsvMapping();
        datesSeules.setColDate(0);
        assertFalse(datesSeules.isUtilisable(), "une date sans montant ne suffit pas");
    }

    // ------------------------------------------------- l'export ING reel

    /**
     * L'export ING, tel qu'un club l'a reellement telecharge.
     *
     * <p>Il a revele deux defauts que rien d'autre n'aurait montres, et ce test
     * les verrouille : « Compte contrepartie » repondait a la fois a la
     * recherche d'un IBAN et — par sous-chaine — a celle d'un nom, de sorte que
     * la contrepartie devenait un numero de compte sur toutes les lignes ; et
     * la communication etait prise dans « Details du mouvement », vide sur les
     * virements, au lieu de « Libelles », qui porte tout.</p>
     */
    private static final String EXPORT_ING = """
            Numéro de compte;Nom du compte;Compte contrepartie;Numéro de mouvement;Date comptable;Date valeur;Montant;Devise;Libellés;Détails du mouvement;Message
            BE43363162927001;CLUB ASBL;BE65068221632596;3;04/01/2025;04/01/2025;-100,00;EUR;Virement en euros (SEPA): ING app Vers: FFFKAMA - BE65068221632596 Communication: ***700/0134/87387*** Info personnelle: af14;;
            BE43363162927001;CLUB ASBL;BE46063779055636;4;05/01/2025;05/01/2025;-19,65;EUR;Virement en euros (SEPA): ING app Vers: Aliya LECHKAR - BE46063779055636 Communication: volontariat decembre 2024;;
            BE43363162927001;CLUB ASBL;;1;01/01/2025;31/12/2024;-17,30;EUR;Décompte de frais n° 270091123;FACTURE n° 2024/01/003818845;
            """;

    @Test
    void l_export_ing_est_lu_sans_reglage() {
        List<MouvementBancaire> lignes = parser.lire(EXPORT_ING);

        assertEquals(3, lignes.size());
        assertEquals(LocalDate.of(2025, 1, 4), lignes.get(0).valeur(), "la date VALEUR, pas la comptable");
        assertEquals(-10000L, lignes.get(0).centimesSignes());
    }

    @Test
    void la_contrepartie_est_un_nom_et_non_le_numero_de_compte() {
        List<MouvementBancaire> lignes = parser.lire(EXPORT_ING);

        // « Compte contrepartie » est l'IBAN. Le nom, lui, vit dans le recit du
        // virement : sans extraction, la colonne restait vide — ou pire,
        // recevait l'IBAN.
        assertEquals("FFFKAMA", lignes.get(0).contrepartie());
        assertEquals("Aliya LECHKAR", lignes.get(1).contrepartie());
        assertEquals("BE65068221632596", lignes.get(0).iban());
        assertEquals("BE46063779055636", lignes.get(1).iban());
    }

    @Test
    void la_communication_vient_des_libelles_et_la_structuree_en_est_extraite() {
        List<MouvementBancaire> lignes = parser.lire(EXPORT_ING);

        assertTrue(lignes.get(0).communication().contains("Vers: FFFKAMA"),
                "la communication vient de Libelles, pas de Details du mouvement");
        assertEquals("700013487387", lignes.get(0).structuree(),
                "la communication structuree ***700/0134/87387*** est reconnue");
        assertNull(lignes.get(1).structuree(), "une communication libre n'en fabrique pas");
    }

    @Test
    void une_ligne_sans_contrepartie_ne_recoit_pas_un_nom_invente() {
        List<MouvementBancaire> lignes = parser.lire(EXPORT_ING);

        // Frais bancaires : ni compte ni nom en face. Mieux vaut vide qu'un
        // fragment de phrase.
        assertNull(lignes.get(2).iban());
        assertNull(lignes.get(2).contrepartie());
    }

    @Test
    void un_fichier_vide_ou_sans_mouvement_est_refuse() {
        assertThrows(BankCsvParser.CsvException.class, () -> parser.lire("   "));
        assertThrows(BankCsvParser.CsvException.class, () -> parser.lire("Date valeur;Montant\n"));
    }
}
