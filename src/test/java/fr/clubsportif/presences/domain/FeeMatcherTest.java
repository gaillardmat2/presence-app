package fr.clubsportif.presences.domain;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * La reconnaissance d'un membre dans un libelle de virement.
 *
 * <p>Les cas viennent de ce qu'on lit vraiment sur un extrait ING : le libelle
 * complet du virement SEPA, avec la mention « De: », la communication libre, et
 * parfois une reference structuree.</p>
 */
class FeeMatcherTest {

    private static final List<String> MUTUELLES = Mutuelles.pour("Mutualite Saint-Michel");

    private static final List<FeeMatcher.Personne> GENS = List.of(
            new FeeMatcher.Personne(1L, "Aliya", "Lechkar"),
            new FeeMatcher.Personne(2L, "Jean", "Van Den Berghe"),
            new FeeMatcher.Personne(3L, "Colleen", "Lee"),
            new FeeMatcher.Personne(4L, "Marie", "Dupont"),
            new FeeMatcher.Personne(5L, "Luc", "Dupont"));

    @Test
    @DisplayName("Nom complet et mutuelle : la reconnaissance la plus sure")
    void nomCompletEtMutuelle() {
        List<FeeMatcher.Proposition> p = FeeMatcher.proposer(
                "Virement en euros (SEPA) De: SOLIDARIS Communication: cotisation Aliya LECHKAR saison",
                GENS, MUTUELLES, false);

        assertEquals(1, p.size());
        assertEquals(1L, p.get(0).personne().id());
        assertEquals("SOLIDARIS", p.get(0).indices().mutuelle());
        assertEquals(3, p.get(0).indices().force());
    }

    @Test
    @DisplayName("Le nom complet suffit, meme sans mutuelle")
    void nomCompletSeul() {
        List<FeeMatcher.Proposition> p =
                FeeMatcher.proposer("Communication: LECHKAR Aliya", GENS, MUTUELLES, false);

        assertEquals(1, p.size());
        assertEquals(2, p.get(0).indices().force());
    }

    @Test
    @DisplayName("Un patronyme seul ne suffit pas : trop de gens le portent")
    void patronymeSeulIgnore() {
        assertTrue(FeeMatcher.proposer("Communication: virement LECHKAR", GENS, MUTUELLES, false)
                .isEmpty());
    }

    @Test
    @DisplayName("Un patronyme flanque d'une mutuelle, si")
    void patronymeEtMutuelle() {
        List<FeeMatcher.Proposition> p =
                FeeMatcher.proposer("De: PARTENAMUT sport LECHKAR", GENS, MUTUELLES, false);

        assertEquals(1, p.size());
        assertEquals(2, p.get(0).indices().force());
    }

    @Test
    @DisplayName("Un montant conforme au bareme est un second signal a part entiere")
    void montantCommeSecondSignal() {
        assertEquals(1, FeeMatcher.proposer("Virement LECHKAR", GENS, MUTUELLES, true).size());
    }

    @Test
    @DisplayName("Deux homonymes donnent deux propositions, jamais un choix")
    void homonymie() {
        assertEquals(2, FeeMatcher.proposer("Cotisation DUPONT Marie et DUPONT Luc",
                GENS, MUTUELLES, false).size());
    }

    @Test
    @DisplayName("Le plus sur d'abord")
    void ordreDesPropositions() {
        List<FeeMatcher.Personne> deuxLechkar = List.of(
                new FeeMatcher.Personne(1L, "Aliya", "Lechkar"),
                new FeeMatcher.Personne(9L, "Ines", "Lechkar"));

        List<FeeMatcher.Proposition> p = FeeMatcher.proposer(
                "SOLIDARIS cotisation Aliya LECHKAR", deuxLechkar, MUTUELLES, false);

        assertEquals(2, p.size());
        assertEquals(1L, p.get(0).personne().id(), "celle dont le prenom figure aussi");
    }

    @Test
    @DisplayName("Un nom compose se cherche d'un seul tenant")
    void nomCompose() {
        List<FeeMatcher.Proposition> p =
                FeeMatcher.proposer("Cotisation Jean VAN DEN BERGHE", GENS, MUTUELLES, false);

        assertEquals(2L, p.get(0).personne().id());
    }

    @Test
    @DisplayName("Jamais de sous-chaine : LEE n'est pas dans COLLEEN")
    void pasDeSousChaine() {
        assertTrue(FeeMatcher.proposer("Remboursement COLLEEN", GENS, MUTUELLES, false).isEmpty());
        assertEquals(1, FeeMatcher.proposer("Cotisation COLLEEN LEE", GENS, MUTUELLES, false).size());
    }

    @Test
    @DisplayName("Casse, accents et ponctuation sont sans effet")
    void normalisation() {
        List<FeeMatcher.Proposition> p =
                FeeMatcher.proposer("COTISATION: van den berghe, jean.", GENS, MUTUELLES, false);

        assertEquals(2L, p.get(0).personne().id());
    }

    @Test
    @DisplayName("Une mutuelle ajoutee par le club est cherchee comme les autres")
    void mutuelleDuClub() {
        List<FeeMatcher.Proposition> p =
                FeeMatcher.proposer("MUTUALITE SAINT MICHEL - LECHKAR", GENS, MUTUELLES, false);

        assertEquals("MUTUALITE SAINT MICHEL", p.get(0).indices().mutuelle());
    }

    @Test
    @DisplayName("Le nom de mutuelle le plus long l'emporte sur celui qu'il contient")
    void leLongGagne() {
        assertEquals("MUTUALITE CHRETIENNE",
                Mutuelles.dans("VIREMENT MUTUALITE CHRETIENNE X", Mutuelles.pour(null)));
    }

    @Test
    @DisplayName("« CM » ne se reconnait pas au milieu d'une reference structuree")
    void pasDeMutuelleDansUnNombre() {
        assertNull(Mutuelles.dans(Mutuelles.normalise("***700/0134/87387*** CMD"),
                Mutuelles.pour(null)));
    }

    @Test
    @DisplayName("Un libelle vide ne propose rien")
    void libelleVide() {
        assertTrue(FeeMatcher.proposer("", GENS, MUTUELLES, false).isEmpty());
        assertTrue(FeeMatcher.proposer(null, GENS, MUTUELLES, false).isEmpty());
    }
}
