package fr.clubsportif.presences.domain;

/**
 * D'ou vient un extrait.
 *
 * <p>Ce n'est pas une etiquette decorative. Un fichier depose par un gerant a
 * ete choisi par quelqu'un ; un fichier ramasse dans une boite mail est arrive
 * tout seul, envoye par une adresse. Quand une ligne parait fausse, la premiere
 * question est « qui a mis ce fichier la », et cette colonne y repond.</p>
 */
public enum StatementSource {

    MANUEL("Déposé à la main"),
    BOITE_MAIL("Relevé dans la boîte mail");

    private final String label;

    StatementSource(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }
}
