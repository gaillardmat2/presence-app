package fr.clubsportif.presences.service;

import fr.clubsportif.presences.domain.SurveyQuestion;
import fr.clubsportif.presences.domain.SurveyResponse;
import fr.clubsportif.presences.service.XlsxWriter.Cell;
import org.springframework.stereotype.Service;

import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Le classeur d'un sondage : la synthese, puis les reponses une par une.
 *
 * <h2>Deux feuilles, deux usages</h2>
 * « Synthese » se lit&nbsp;: combien ont repondu quoi, question par question.
 * « Par personne » se travaille&nbsp;: une ligne par repondant, une colonne par
 * question, de quoi filtrer et croiser dans un tableur. Les deux dans le meme
 * fichier, parce qu'on ne sait jamais d'avance laquelle on voudra.
 *
 * <h2>L'anonymat traverse l'export</h2>
 * Les colonnes d'identite n'existent pas sur un sondage anonyme. Ce n'est pas une
 * precaution supplementaire&nbsp;: il n'y a rien a ecrire, l'auteur n'a jamais
 * ete enregistre. La colonne serait vide, et une colonne vide invite a chercher
 * ce qui devrait y etre.
 */
@Service
public class SurveyExportService {

    private static final DateTimeFormatter QUAND =
            DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm").withLocale(Locale.FRENCH);

    public String nomDeFichier(String titre) {
        return "sondage-" + XlsxWriter.nettoyerNom(titre).toLowerCase(Locale.ROOT)
                .replace(' ', '-') + ".xlsx";
    }

    public byte[] classeur(SurveyService.Resultats resultats) {
        XlsxWriter classeur = new XlsxWriter();
        synthese(classeur, resultats);
        parPersonne(classeur, resultats);
        return classeur.enOctets();
    }

    private void synthese(XlsxWriter classeur, SurveyService.Resultats resultats) {
        XlsxWriter.Feuille feuille = classeur.feuille("Synthese")
                .impression(XlsxWriter.Impression.a4Portrait())
                .sansEnteteEnPremiereLigne()
                .largeurs(60, 14, 12);

        feuille.ligne(Cell.gras(resultats.getSondage().getTitle()));
        feuille.ligne(Cell.texte(resultats.getSondage().getClub().getDisplayName()));
        feuille.ligne(Cell.texte(resultats.getNombre() + " reponse(s)"
                + (resultats.getSondage().isReellementAnonyme() ? " — sondage anonyme" : "")));
        feuille.ligneVide();

        for (SurveyService.Synthese synthese : resultats.getSyntheses()) {
            feuille.ligne(Cell.gras(synthese.getQuestion().getPosition()
                    + ". " + synthese.getQuestion().getLabel()));

            if (synthese.isComptable()) {
                feuille.ligne(Cell.entete("Reponse"), Cell.entete("Nombre"), Cell.entete("%"));
                for (SurveyService.Compte compte : synthese.getComptes()) {
                    feuille.ligne(Cell.texte(compte.getValeur()),
                            Cell.nombre(compte.getCombien()),
                            Cell.nombre(compte.getPourcent()));
                }
            } else {
                feuille.ligne(Cell.entete("Reponses libres"));
                for (String texte : synthese.getTextes()) {
                    feuille.ligne(Cell.texte(texte));
                }
                if (synthese.getTextes().isEmpty()) {
                    feuille.ligne(Cell.texte("(aucune)"));
                }
            }
            feuille.ligneVide();
        }
    }

    private void parPersonne(XlsxWriter classeur, SurveyService.Resultats resultats) {
        boolean anonyme = resultats.getSondage().isReellementAnonyme();
        List<SurveyQuestion> questions = resultats.getQuestions();

        // Identite : Nom, Prenom, E-mail — uniquement ce que la reponse stocke.
        int colonnesIdentite = anonyme ? 0 : 3;
        int[] largeurs = new int[questions.size() + 2 + colonnesIdentite];
        largeurs[0] = 6;
        largeurs[1] = 18;
        if (!anonyme) {
            largeurs[2] = 16;
            largeurs[3] = 16;
            largeurs[4] = 28;
        }
        for (int i = 2 + colonnesIdentite; i < largeurs.length; i++) {
            largeurs[i] = 26;
        }

        XlsxWriter.Feuille feuille = classeur.feuille("Par personne")
                .impression(XlsxWriter.Impression.a4Paysage())
                .largeurs(largeurs);

        List<String> entetes = new ArrayList<>();
        entetes.add("N°");
        entetes.add("Envoyée le");
        if (!anonyme) {
            entetes.add("Nom");
            entetes.add("Prénom");
            entetes.add("E-mail");
        }
        for (SurveyQuestion question : questions) {
            entetes.add(question.getPosition() + ". " + question.getLabel());
        }
        feuille.entete(entetes.toArray(new String[0]));

        int numero = 1;
        for (SurveyResponse reponse : resultats.getReponses()) {
            List<Cell> ligne = new ArrayList<>();
            ligne.add(Cell.nombre(numero++));
            ligne.add(Cell.texte(reponse.getSubmittedAt()
                    .atZone(ZoneId.systemDefault()).format(QUAND)));
            if (!anonyme) {
                if (reponse.getMonitor() == null) {
                    ligne.add(Cell.texte(""));
                    ligne.add(Cell.texte(""));
                    ligne.add(Cell.texte(""));
                } else {
                    ligne.add(Cell.texte(reponse.getMonitor().getLastName()));
                    ligne.add(Cell.texte(reponse.getMonitor().getFirstName()));
                    ligne.add(Cell.texte(reponse.getMonitor().getEmail()));
                }
            }
            for (SurveyQuestion question : questions) {
                ligne.add(Cell.texte(resultats.valeur(reponse.getId(), question.getId())));
            }
            feuille.ligne(ligne.toArray(new Cell[0]));
        }
    }
}
