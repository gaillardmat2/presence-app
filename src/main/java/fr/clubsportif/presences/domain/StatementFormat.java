package fr.clubsportif.presences.domain;

/**
 * Le format d'un extrait importe.
 *
 * <p>Ce n'est pas une etiquette : il dit avec quelle confiance les colonnes ont
 * ete lues. Un CODA est normalise — les positions sont fixees par Febelfin, et
 * une ligne mal lue se voit tout de suite. Un CSV depend de la banque qui l'a
 * produit, et deux banques ne nomment pas les memes colonnes de la meme
 * facon.</p>
 */
public enum StatementFormat {

    CODA("CODA", "Format standard belge — le plus fiable"),
    CSV("CSV", "Export de la banque — colonnes reconnues au mieux");

    private final String label;
    private final String description;

    StatementFormat(String label, String description) {
        this.label = label;
        this.description = description;
    }

    public String getLabel() {
        return label;
    }

    public String getDescription() {
        return description;
    }
}
