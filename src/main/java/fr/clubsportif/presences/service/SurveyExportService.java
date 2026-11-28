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
        // La synthese compte les reponses de « Par personne » : cette feuille
        // est creee d'abord, pour que les formules connaissent son nom, puis
        // rangee en dernier.
        XlsxWriter.Feuille parPersonne = parPersonne(classeur, resultats);
        synthese(classeur, resultats, parPersonne);
        classeur.placerALaFin(parPersonne);
        return classeur.enOctets();
    }

    private void synthese(XlsxWriter classeur, SurveyService.Resultats resultats,
                          XlsxWriter.Feuille parPersonne) {
        XlsxWriter.Feuille feuille = classeur.feuille("Synthese")
                .impression(XlsxWriter.Impression.a4Portrait())
                .sansEnteteEnPremiereLigne()
                .largeurs(60, 14, 12);

        feuille.ligne(Cell.gras(resultats.getSondage().getTitle()));
        feuille.ligne(Cell.texte(resultats.getSondage().getClub().getDisplayName()));
        String suffixe = " reponse(s)"
                + (resultats.getSondage().isReellementAnonyme() ? " — sondage anonyme" : "");
        feuille.ligne(Cell.formuleTexte("(COUNTA(" + XlsxWriter.ref(parPersonne, "$A:$A") + ")-1)&"
                        + XlsxWriter.texteFormule(suffixe),
                resultats.getNombre() + suffixe, XlsxWriter.Style.NORMAL));
        feuille.ligneVide();

        for (SurveyService.Synthese synthese : resultats.getSyntheses()) {
            feuille.ligne(Cell.gras(synthese.getQuestion().getPosition()
                    + ". " + synthese.getQuestion().getLabel()));

            if (synthese.isComptable()) {
                feuille.ligne(Cell.entete("Reponse"), Cell.entete("Nombre"), Cell.entete("%"));
                // La colonne de la question sur « Par personne » : chaque case
                // y porte les choix d'une reponse, separes par « ; ».
                String colonne = XlsxWriter.lettre(colonneDe(resultats, synthese.getQuestion()));
                int derniere = Math.max(2, resultats.getNombre() + 1);
                String reponses = XlsxWriter.ref(parPersonne,
                        "$" + colonne + "$2:$" + colonne + "$" + derniere);
                int premiere = feuille.nombreDeLignes() + 1;
                int fin = premiere + synthese.getComptes().size() - 1;
                long totalEnCache = 0;
                for (SurveyService.Compte compte : synthese.getComptes()) {
                    totalEnCache += compte.getCombien();
                }
                for (SurveyService.Compte compte : synthese.getComptes()) {
                    int r = feuille.nombreDeLignes() + 1;
                    // Un choix compte quand il figure, entier, entre deux
                    // separateurs : « Non » ne doit pas compter « Non merci ».
                    // FIND et non SEARCH : un « ? » dans un choix serait sinon
                    // pris pour un joker.
                    String combien = "SUMPRODUCT(--ISNUMBER(FIND(\" ; \"&A" + r + "&\" ; \","
                            + "\" ; \"&" + reponses + "&\" ; \")))";
                    feuille.ligne(Cell.texte(compte.getValeur()),
                            Cell.formule(combien, compte.getCombien(), XlsxWriter.Style.NORMAL),
                            Cell.formule("IF(SUM($B$" + premiere + ":$B$" + fin + ")=0,0,B" + r
                                            + "/SUM($B$" + premiere + ":$B$" + fin + "))",
                                    totalEnCache == 0 ? 0 : compte.getCombien() / (double) totalEnCache,
                                    XlsxWriter.Style.POURCENT));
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

    /** La colonne (en partant de zero) d'une question sur « Par personne ». */
    private static int colonneDe(SurveyService.Resultats resultats, SurveyQuestion question) {
        int identite = resultats.getSondage().isReellementAnonyme() ? 0 : 3;
        return 2 + identite + resultats.getQuestions().indexOf(question);
    }

    private XlsxWriter.Feuille parPersonne(XlsxWriter classeur, SurveyService.Resultats resultats) {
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
                String valeur = resultats.valeur(reponse.getId(), question.getId());
                if (question.getType().isComptable()) {
                    // Les choix tels que la synthese les compte : nettoyes de
                    // leurs espaces, separes par « ; ». Les formules de la
                    // synthese les retrouvent ainsi a coup sur.
                    valeur = String.join(" ; ", fr.clubsportif.presences.domain.QuestionType
                            .choix(valeur.replace(" ; ", "\n")));
                }
                ligne.add(Cell.texte(valeur));
            }
            feuille.ligne(ligne.toArray(new Cell[0]));
        }
        return feuille;
    }
}
