package fr.clubsportif.presences.domain;

import java.util.ArrayList;
import java.util.List;

/**
 * Lit plusieurs questions ecrites d'un coup, une par ligne.
 *
 * <h2>Pourquoi une syntaxe, et pas dix formulaires</h2>
 * Un questionnaire de club en compte souvent quinze. Les ajouter un par un,
 * chacun avec son aller-retour au serveur, prend un quart d'heure et decourage
 * d'ecrire le sondage qu'on avait en tete. Ici on ecrit la liste comme on la
 * dicterait, et l'application la met en forme.
 *
 * <h2>La syntaxe tient en trois regles</h2>
 * <pre>
 * Nom de l'enfant *
 * Participera au stage ? [oui/non] *
 * Jours souhaites [multiple] : Lundi | Mardi | Mercredi
 * Remarques [long]
 * </pre>
 * <ul>
 *   <li>Une <strong>etoile</strong> finale rend la question obligatoire.</li>
 *   <li>Un <strong>type entre crochets</strong> : texte, long, choix, multiple,
 *       liste, nombre, date, oui/non. Absent, c'est du texte court — ou un choix
 *       unique si des propositions suivent.</li>
 *   <li>Les <strong>propositions</strong> apres « : », separees par « | ».</li>
 * </ul>
 *
 * <h2>Ce que fait ce lecteur, et ce qu'il ne fait pas</h2>
 * Il lit et signale, il n'enregistre rien : c'est du texte, et cela se teste
 * comme tel. Une ligne fautive est refusee <strong>en nommant son numero</strong>
 * — « ligne 3 » se retrouve dans la zone de saisie, « une question est invalide »
 * ne se retrouve nulle part.
 */
public final class QuestionDraft {

    /** Une question lue, prete a etre enregistree. */
    public record Brouillon(QuestionType type, String intitule, boolean obligatoire,
                            List<String> propositions) {
    }

    /** Ce qui a ete lu, et ce qui n'a pas pu l'etre. */
    public record Lecture(List<Brouillon> questions, List<String> erreurs) {

        public boolean valide() {
            return erreurs.isEmpty();
        }
    }

    private QuestionDraft() {
    }

    /** Les noms de type acceptes entre crochets. */
    private static QuestionType type(String marqueur) {
        return switch (marqueur.trim().toLowerCase()) {
            case "texte", "court", "text" -> QuestionType.TEXTE_COURT;
            case "long", "paragraphe" -> QuestionType.TEXTE_LONG;
            case "choix", "unique" -> QuestionType.CHOIX_UNIQUE;
            case "multiple", "cases" -> QuestionType.CHOIX_MULTIPLE;
            case "liste", "deroulante" -> QuestionType.LISTE;
            case "nombre", "chiffre" -> QuestionType.NOMBRE;
            case "date" -> QuestionType.DATE;
            case "oui/non", "ouinon", "oui-non", "booleen" -> QuestionType.OUI_NON;
            default -> null;
        };
    }

    public static Lecture lire(String texte) {
        List<Brouillon> questions = new ArrayList<>();
        List<String> erreurs = new ArrayList<>();
        if (texte == null || texte.isBlank()) {
            return new Lecture(questions, erreurs);
        }

        String[] lignes = texte.split("\\R");
        for (int i = 0; i < lignes.length; i++) {
            String ligne = lignes[i].trim();
            if (ligne.isEmpty()) {
                continue;
            }
            int numero = i + 1;

            // Les propositions, apres le premier « : » qui suit l'intitule.
            List<String> propositions = new ArrayList<>();
            int deuxPoints = ligne.indexOf(':');
            if (deuxPoints >= 0) {
                for (String proposition : ligne.substring(deuxPoints + 1).split("\\|")) {
                    String propre = proposition.trim();
                    if (!propre.isEmpty()) {
                        propositions.add(propre);
                    }
                }
                ligne = ligne.substring(0, deuxPoints).trim();
            }

            // Le type, entre crochets, ou qu'il soit sur la ligne.
            QuestionType type = null;
            int ouvre = ligne.indexOf('[');
            int ferme = ligne.indexOf(']', ouvre + 1);
            if (ouvre >= 0 && ferme > ouvre) {
                String marqueur = ligne.substring(ouvre + 1, ferme);
                type = type(marqueur);
                if (type == null) {
                    erreurs.add("Ligne " + numero + " : type « " + marqueur.trim()
                            + " » inconnu. Types acceptés : texte, long, choix, multiple, "
                            + "liste, nombre, date, oui/non.");
                    continue;
                }
                ligne = (ligne.substring(0, ouvre) + ligne.substring(ferme + 1)).trim();
            }

            // L'etoile finale : obligatoire.
            boolean obligatoire = ligne.endsWith("*");
            if (obligatoire) {
                ligne = ligne.substring(0, ligne.length() - 1).trim();
            }

            String intitule = ligne.trim();
            if (intitule.isEmpty()) {
                erreurs.add("Ligne " + numero + " : il manque l'intitulé de la question.");
                continue;
            }
            if (intitule.length() > 300) {
                erreurs.add("Ligne " + numero + " : l'intitulé dépasse 300 caractères.");
                continue;
            }

            // Sans type declare, des propositions font un choix unique : c'est
            // ce que veut dire une liste de reponses ecrite a la main.
            if (type == null) {
                type = propositions.isEmpty() ? QuestionType.TEXTE_COURT : QuestionType.CHOIX_UNIQUE;
            }

            if (type.isAvecChoix() && propositions.size() < 2) {
                erreurs.add("Ligne " + numero + " : « " + intitule
                        + " » est une question à choix et a besoin d'au moins deux propositions, "
                        + "après « : » et séparées par « | ».");
                continue;
            }
            if (!type.isAvecChoix() && !propositions.isEmpty()) {
                erreurs.add("Ligne " + numero + " : « " + intitule + " » est de type "
                        + type.getLabel().toLowerCase() + " et n'attend pas de propositions.");
                continue;
            }

            questions.add(new Brouillon(type, intitule, obligatoire, propositions));
        }

        return new Lecture(questions, erreurs);
    }
}
