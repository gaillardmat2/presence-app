package fr.clubsportif.presences.service;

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

    @Test
    void un_fichier_vide_ou_sans_mouvement_est_refuse() {
        assertThrows(BankCsvParser.CsvException.class, () -> parser.lire("   "));
        assertThrows(BankCsvParser.CsvException.class, () -> parser.lire("Date valeur;Montant\n"));
    }
}
