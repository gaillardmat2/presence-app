package fr.clubsportif.presences.domain;

import java.util.ArrayList;
import java.util.List;

/**
 * Les rubriques du modele legal belge, pour une petite ASBL en comptabilite
 * simplifiee.
 *
 * <h2>Pourquoi elles ne sont pas parametrables</h2>
 * L'etat annuel des recettes et depenses depose au greffe reprend ces rubriques
 * <strong>telles quelles</strong> : elles ne sont pas un choix de presentation
 * mais la forme imposee. Les rendre modifiables aurait permis de tenir un livre
 * qu'on ne peut pas deposer, et le club ne s'en serait apercu qu'au moment du
 * depot. Un libelle libre existe sur chaque mouvement pour dire le detail.
 *
 * <h2>Le libelle « Autres »</h2>
 * Les deux rubriques « Autres » sont dans le modele. Elles ne sont pas un
 * fourre-tout : au-dela de quelques lignes, c'est le signe qu'une rubrique plus
 * juste existe, et l'ecran le rappelle.
 */
public enum CashCategory {

    COTISATIONS(CashDirection.RECETTE, "Cotisations"),
    DONS_ET_LEGS(CashDirection.RECETTE, "Dons et legs"),
    SUBSIDES(CashDirection.RECETTE, "Subsides"),
    AUTRES_RECETTES(CashDirection.RECETTE, "Autres recettes"),

    MARCHANDISES(CashDirection.DEPENSE, "Marchandises"),
    REMUNERATIONS(CashDirection.DEPENSE, "Rémunérations"),
    SERVICES_ET_BIENS_DIVERS(CashDirection.DEPENSE, "Services et biens divers"),
    AUTRES_DEPENSES(CashDirection.DEPENSE, "Autres dépenses");

    private final CashDirection direction;
    private final String label;

    CashCategory(CashDirection direction, String label) {
        this.direction = direction;
        this.label = label;
    }

    public CashDirection getDirection() {
        return direction;
    }

    public String getLabel() {
        return label;
    }

    /** Les rubriques d'un sens, dans l'ordre du modele legal. */
    public static List<CashCategory> of(CashDirection direction) {
        List<CashCategory> rubriques = new ArrayList<>();
        for (CashCategory category : values()) {
            if (category.direction == direction) {
                rubriques.add(category);
            }
        }
        return rubriques;
    }

    public static CashCategory parse(String nom) {
        if (nom == null || nom.isBlank()) {
            return null;
        }
        for (CashCategory category : values()) {
            if (category.name().equals(nom.trim())) {
                return category;
            }
        }
        return null;
    }
}
