package fr.clubsportif.presences.domain;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * La saisie rapide : plusieurs questions ecrites d'un coup, une par ligne.
 */
class QuestionDraftTest {

    private static final String EXEMPLE = """
            Nom de l'enfant *
            Participera au stage ? [oui/non] *
            Jours souhaites [multiple] : Lundi | Mardi | Mercredi
            Taille du t-shirt : S | M | L
            Remarques [long]
            Age [nombre]
            Date de retour [date]
            """;

    @Test
    @DisplayName("Une ligne, une question")
    void lectureComplete() {
        QuestionDraft.Lecture lecture = QuestionDraft.lire(EXEMPLE);

        assertTrue(lecture.valide());
        assertEquals(7, lecture.questions().size());
    }

    @Test
    @DisplayName("L'etoile finale rend la question obligatoire, et disparait de l'intitule")
    void etoileObligatoire() {
        QuestionDraft.Brouillon premiere = QuestionDraft.lire(EXEMPLE).questions().get(0);

        assertTrue(premiere.obligatoire());
        assertEquals("Nom de l'enfant", premiere.intitule());
        assertEquals(QuestionType.TEXTE_COURT, premiere.type());
    }

    @Test
    @DisplayName("Le type entre crochets est lu, puis retire de l'intitule")
    void typeEntreCrochets() {
        QuestionDraft.Brouillon troisieme = QuestionDraft.lire(EXEMPLE).questions().get(2);

        assertEquals(QuestionType.CHOIX_MULTIPLE, troisieme.type());
        assertEquals("Jours souhaites", troisieme.intitule());
        assertEquals(3, troisieme.propositions().size());
    }

    @Test
    @DisplayName("Des propositions sans type declare font un choix unique")
    void propositionsSansType() {
        QuestionDraft.Brouillon quatrieme = QuestionDraft.lire(EXEMPLE).questions().get(3);

        assertEquals(QuestionType.CHOIX_UNIQUE, quatrieme.type());
        assertFalse(quatrieme.obligatoire());
    }

    @Test
    @DisplayName("Une erreur nomme son numero de ligne : c'est ce qui la rend trouvable")
    void erreursNumerotees() {
        QuestionDraft.Lecture lecture = QuestionDraft.lire(
                "Bonne question\nMauvaise [inconnu]\nChoix sans propositions [choix]\n[long]");

        assertEquals(1, lecture.questions().size(), "la ligne valide est gardee");
        assertEquals(3, lecture.erreurs().size());
        assertTrue(lecture.erreurs().get(0).startsWith("Ligne 2"));
        assertTrue(lecture.erreurs().get(1).startsWith("Ligne 3"));
        assertTrue(lecture.erreurs().get(2).startsWith("Ligne 4"));
    }

    @Test
    @DisplayName("Une seule proposition ne fait pas un choix : on ne devine pas la seconde")
    void uneSeuleProposition() {
        assertEquals(1, QuestionDraft.lire("Couleur : bleu").erreurs().size());
    }

    @Test
    @DisplayName("Un type sans choix n'accepte pas de propositions")
    void propositionsRefusees() {
        assertEquals(1, QuestionDraft.lire("Age [nombre] : 10 | 20").erreurs().size());
    }

    @Test
    @DisplayName("Rien a lire n'est pas une erreur")
    void rienALire() {
        assertTrue(QuestionDraft.lire("").questions().isEmpty());
        assertTrue(QuestionDraft.lire(null).questions().isEmpty());
        assertTrue(QuestionDraft.lire("\n\n   \n").questions().isEmpty());
        assertTrue(QuestionDraft.lire("\n\n   \n").valide());
    }
}
