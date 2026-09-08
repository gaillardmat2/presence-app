package fr.clubsportif.presences.domain;

import java.util.ArrayList;
import java.util.List;

/**
 * Les formes qu'une question peut prendre.
 *
 * <h2>Ce socle et pas davantage</h2>
 * Huit types couvrent l'immense majorite des formulaires qu'un club ecrit :
 * inscription a un stage, disponibilites, avis sur une saison, commande de
 * tenues. Les echelles de satisfaction, les notations en etoiles et le depot de
 * fichier viendront si le besoin se presente — chacun ajoute un mode de saisie,
 * un mode d'affichage et un mode d'export, et ce n'est pas gratuit.
 *
 * <h2>Les choix sont du texte</h2>
 * Les propositions d'une question a choix sont saisies une par ligne. Une table
 * d'options aurait ete plus propre en theorie ; en pratique elles ne se lisent
 * jamais qu'ensemble, et se reordonnent en reordonnant des lignes.
 */
public enum QuestionType {

    TEXTE_COURT("Texte court", false, false),
    TEXTE_LONG("Texte long", false, false),
    CHOIX_UNIQUE("Choix unique", true, false),
    CHOIX_MULTIPLE("Choix multiple", true, true),
    LISTE("Liste déroulante", true, false),
    NOMBRE("Nombre", false, false),
    DATE("Date", false, false),
    OUI_NON("Oui / Non", false, false);

    private final String label;
    private final boolean avecChoix;
    private final boolean multiple;

    QuestionType(String label, boolean avecChoix, boolean multiple) {
        this.label = label;
        this.avecChoix = avecChoix;
        this.multiple = multiple;
    }

    public String getLabel() {
        return label;
    }

    /** La question propose-t-elle une liste de reponses ecrites d'avance ? */
    public boolean isAvecChoix() {
        return avecChoix;
    }

    /** Plusieurs reponses peuvent-elles etre cochees ? */
    public boolean isMultiple() {
        return multiple;
    }

    /**
     * Les types qui se pretent a une repartition chiffree.
     *
     * <p>Compter les occurrences d'un texte libre n'aurait aucun sens : trente
     * reponses donneraient trente barres a une occurrence. La synthese se
     * limite donc a ce qui est reellement comptable, et le reste s'affiche en
     * liste.</p>
     */
    public boolean isComptable() {
        return avecChoix || this == OUI_NON;
    }

    public static QuestionType parse(String nom) {
        if (nom == null || nom.isBlank()) {
            return null;
        }
        for (QuestionType type : values()) {
            if (type.name().equals(nom.trim())) {
                return type;
            }
        }
        return null;
    }

    /** Les lignes non vides d'une saisie de choix. */
    public static List<String> choix(String texte) {
        List<String> resultat = new ArrayList<>();
        if (texte == null) {
            return resultat;
        }
        for (String ligne : texte.split("\\R")) {
            String propre = ligne.trim();
            if (!propre.isEmpty()) {
                resultat.add(propre);
            }
        }
        return resultat;
    }
}
