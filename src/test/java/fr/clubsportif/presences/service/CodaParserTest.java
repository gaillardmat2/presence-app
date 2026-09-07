package fr.clubsportif.presences.service;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Les positions du CODA, verrouillees.
 *
 * <h2>Pourquoi ce test existe</h2>
 * Un decalage d'un caractere ne casse rien : il transforme un montant en un
 * autre montant, tout aussi plausible, et une date en une autre date. C'est
 * exactement le genre d'erreur qu'aucune relecture ne rattrape et qui se
 * decouvre au moment du depot des comptes. Les enregistrements ci-dessous sont
 * construits position par position, a partir de la norme : si une constante du
 * lecteur bouge, ce test tombe.
 */
class CodaParserTest {

    private final CodaParser parser = new CodaParser();

    /**
     * Fabrique un enregistrement de 128 caracteres en posant des zones a des
     * positions donnees, comptees comme dans la norme (1 pour le premier
     * caractere). Ecrire le fichier ainsi, plutot que d'aligner des espaces a
     * la main, est ce qui rend le test lisible et fiable.
     */
    private static String enregistrement(String prefixe, Object... zones) {
        char[] ligne = new char[128];
        java.util.Arrays.fill(ligne, ' ');
        for (int i = 0; i < prefixe.length(); i++) {
            ligne[i] = prefixe.charAt(i);
        }
        for (int i = 0; i < zones.length; i += 2) {
            int position = (Integer) zones[i];
            String valeur = (String) zones[i + 1];
            for (int j = 0; j < valeur.length(); j++) {
                ligne[position - 1 + j] = valeur.charAt(j);
            }
        }
        return new String(ligne);
    }

    /** Un debit de 12,55 EUR le 14 mars 2026, communication libre. */
    private static String debit() {
        return enregistrement("21",
                32, "1",                     // signe : debit
                33, "000000000012550",       // 15 chiffres, 3 decimales -> 12,550 EUR
                48, "140326",                // date valeur JJMMAA
                62, "0",                     // communication libre
                63, "FACTURE TAPIS 2026-014");
    }

    @Test
    void un_debit_est_negatif_et_son_montant_est_en_centimes() {
        List<MouvementBancaire> mouvements = parser.lire(debit());

        assertEquals(1, mouvements.size());
        MouvementBancaire m = mouvements.get(0);
        // La norme compte en milliemes : 12550 milliemes = 1255 centimes = 12,55 EUR
        assertEquals(-1255L, m.centimesSignes(), "le debit doit etre negatif, en centimes");
        assertEquals(LocalDate.of(2026, 3, 14), m.valeur());
        assertEquals("FACTURE TAPIS 2026-014", m.communication());
    }

    @Test
    void un_credit_est_positif() {
        String ligne = enregistrement("21",
                32, "0",
                33, "000000000250000",
                48, "010926",
                62, "0",
                63, "COTISATION");

        MouvementBancaire m = parser.lire(ligne).get(0);
        assertEquals(25000L, m.centimesSignes(), "250,00 EUR en centimes");
        assertEquals(LocalDate.of(2026, 9, 1), m.valeur());
    }

    @Test
    void la_communication_structuree_est_lue_quand_le_type_le_dit() {
        String ligne = enregistrement("21",
                32, "0",
                33, "000000000100000",
                48, "150426",
                62, "1",                       // structuree
                63, "123456789012 SUITE IGNOREE");

        MouvementBancaire m = parser.lire(ligne).get(0);
        assertEquals("123456789012", m.structuree());
        assertNull(m.communication(), "une communication structuree ne remplit pas la communication libre");
    }

    @Test
    void le_nom_et_l_iban_de_la_contrepartie_viennent_du_troisieme_enregistrement() {
        String mouvement = enregistrement("21",
                32, "1", 33, "000000000045000", 48, "200226", 62, "0", 63, "ASSURANCE");
        String tiers = enregistrement("23",
                11, "BE68539007547034                     ",
                48, "AG INSURANCE SA");

        MouvementBancaire m = parser.lire(mouvement + "\n" + tiers).get(0);
        assertEquals("BE68539007547034", m.iban());
        assertEquals("AG INSURANCE SA", m.contrepartie());
    }

    @Test
    void la_communication_se_poursuit_sur_le_deuxieme_enregistrement() {
        String mouvement = enregistrement("21",
                32, "1", 33, "000000000010000", 48, "010326", 62, "0", 63, "ACHAT DE");
        String suite = enregistrement("22", 11, "MATERIEL PEDAGOGIQUE");

        MouvementBancaire m = parser.lire(mouvement + "\n" + suite).get(0);
        assertEquals("ACHAT DE MATERIEL PEDAGOGIQUE", m.communication());
    }

    @Test
    void plusieurs_mouvements_sont_rendus_dans_l_ordre_du_fichier() {
        String entete = enregistrement("0");
        String premier = enregistrement("21", 32, "0", 33, "000000000010000", 48, "010326", 62, "0", 63, "UN");
        String second = enregistrement("21", 32, "1", 33, "000000000020000", 48, "020326", 62, "0", 63, "DEUX");
        String pied = enregistrement("9");

        List<MouvementBancaire> mouvements =
                parser.lire(String.join("\n", entete, premier, second, pied));

        assertEquals(2, mouvements.size());
        assertEquals("UN", mouvements.get(0).communication());
        assertEquals("DEUX", mouvements.get(1).communication());
        assertEquals(1000L, mouvements.get(0).centimesSignes());
        assertEquals(-2000L, mouvements.get(1).centimesSignes());
    }

    @Test
    void une_ligne_raccourcie_par_la_banque_reste_lisible() {
        // Certaines banques rognent les blancs de fin. Refuser le fichier pour
        // cela serait refuser un fichier valide.
        String ligne = enregistrement("21",
                32, "0", 33, "000000000030000", 48, "030326", 62, "0", 63, "COURT").stripTrailing();

        MouvementBancaire m = parser.lire(ligne).get(0);
        assertEquals(3000L, m.centimesSignes());
        assertEquals("COURT", m.communication());
    }

    @Test
    void un_fichier_sans_mouvement_est_refuse_avec_un_message_utile() {
        String seulementEntete = enregistrement("0") + "\n" + enregistrement("9");

        CodaParser.CodaException erreur = assertThrows(CodaParser.CodaException.class,
                () -> parser.lire(seulementEntete));
        assertTrue(erreur.getMessage().contains("CODA"),
                "le message doit dire ce qu'on attendait : " + erreur.getMessage());
    }

    @Test
    void la_troisieme_decimale_est_arrondie_et_non_tronquee() {
        // En euros elle vaut toujours zero. Le jour ou elle ne vaudrait pas
        // zero, tronquer ferait disparaitre de l'argent en silence.
        String ligne = enregistrement("21",
                32, "0", 33, "000000000012556", 48, "010326", 62, "0", 63, "ARRONDI");

        assertEquals(1256L, parser.lire(ligne).get(0).centimesSignes());
    }

    @Test
    void un_fichier_vide_est_refuse() {
        assertThrows(CodaParser.CodaException.class, () -> parser.lire("   "));
    }

    @Test
    void deux_lignes_identiques_ont_la_meme_empreinte_et_deux_lignes_differentes_non() {
        MouvementBancaire un = parser.lire(debit()).get(0);
        MouvementBancaire deux = parser.lire(debit()).get(0);
        assertEquals(un.empreinte(), deux.empreinte());

        // Un centime, soit dix milliemes : c'est le plus petit ecart que la
        // base retient, et il doit suffire a distinguer deux lignes.
        String autre = enregistrement("21",
                32, "1", 33, "000000000012560", 48, "140326", 62, "0", 63, "FACTURE TAPIS 2026-014");
        assertNotEquals(un.empreinte(), parser.lire(autre).get(0).empreinte(),
                "un centime d'ecart doit suffire a distinguer deux lignes");
    }
}
