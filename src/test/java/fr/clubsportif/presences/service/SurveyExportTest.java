package fr.clubsportif.presences.service;

import fr.clubsportif.presences.domain.Club;
import fr.clubsportif.presences.domain.Monitor;
import fr.clubsportif.presences.domain.QuestionType;
import fr.clubsportif.presences.domain.Survey;
import fr.clubsportif.presences.domain.SurveyQuestion;
import fr.clubsportif.presences.domain.SurveyResponse;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Le classeur de sondage : deux feuilles utiles, et l'identite seulement quand
 * elle existe vraiment.
 */
class SurveyExportTest {

    @Test
    void leClasseurContientSyntheseEtParPersonne() {
        byte[] octets = new SurveyExportService().classeur(resultats(false));
        String workbook = piece(octets, "xl/workbook.xml");
        assertTrue(workbook.contains("Synthese"), workbook);
        assertTrue(workbook.contains("Par personne"), workbook);
    }

    @Test
    void laFeuilleParPersonnePorteNomPrenomEmail() {
        byte[] octets = new SurveyExportService().classeur(resultats(false));
        String feuille = piece(octets, "xl/worksheets/sheet2.xml");
        assertTrue(feuille.contains("Nom"), feuille);
        assertTrue(feuille.contains("Prénom") || feuille.contains("Prenom"), feuille);
        assertTrue(feuille.contains("E-mail"), feuille);
        assertTrue(feuille.contains("Dupont"), feuille);
        assertTrue(feuille.contains("Marie"), feuille);
        assertTrue(feuille.contains("marie.dupont@exemple.be"), feuille);
        assertTrue(feuille.contains("Oui"), feuille);
    }

    @Test
    void unSondageAnonymeNExporteAucuneIdentite() {
        byte[] octets = new SurveyExportService().classeur(resultats(true));
        String feuille = piece(octets, "xl/worksheets/sheet2.xml");
        assertTrue(!feuille.contains("Nom") || !feuille.contains("Dupont"), feuille);
        assertTrue(!feuille.contains("marie.dupont@exemple.be"), feuille);
    }

    private SurveyService.Resultats resultats(boolean anonyme) {
        Club club = new Club();
        club.setName("Dojo test");

        Survey sondage = new Survey();
        sondage.setTitle("Disponibilités stage");
        sondage.setClub(club);
        sondage.setAnonymous(anonyme);

        SurveyQuestion question = new SurveyQuestion();
        question.setId(1L);
        question.setPosition(1);
        question.setLabel("Présent ?");
        question.setType(QuestionType.OUI_NON);
        question.setSurvey(sondage);

        Monitor auteur = new Monitor();
        auteur.setFirstName("Marie");
        auteur.setLastName("Dupont");
        auteur.setEmail("marie.dupont@exemple.be");

        SurveyResponse reponse = new SurveyResponse();
        reponse.setId(10L);
        reponse.setSurvey(sondage);
        reponse.setSubmittedAt(Instant.parse("2026-03-15T10:00:00Z"));
        reponse.setMonitor(anonyme ? null : auteur);

        Map<Long, Map<Long, String>> parReponse = new LinkedHashMap<>();
        Map<Long, String> ligne = new LinkedHashMap<>();
        ligne.put(1L, "Oui");
        parReponse.put(10L, ligne);

        List<SurveyService.Compte> comptes = List.of(
                new SurveyService.Compte("Oui", 1, 100, "#c3f53c"),
                new SurveyService.Compte("Non", 0, 0, "#4aa8ff"));
        SurveyService.Synthese synthese = new SurveyService.Synthese(
                question, 1, comptes, List.of());

        return new SurveyService.Resultats(
                sondage,
                List.of(question),
                List.of(reponse),
                parReponse,
                List.of(synthese),
                List.of());
    }

    private String piece(byte[] classeur, String nom) {
        try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(classeur))) {
            ZipEntry entree;
            while ((entree = zip.getNextEntry()) != null) {
                if (entree.getName().equals(nom)) {
                    return new String(zip.readAllBytes(), StandardCharsets.UTF_8);
                }
            }
        } catch (java.io.IOException e) {
            throw new IllegalStateException(e);
        }
        throw new IllegalStateException("Piece absente du classeur : " + nom);
    }
}
