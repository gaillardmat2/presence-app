package fr.clubsportif.presences.domain;

/**
 * Les deux applications que ce logiciel abrite.
 *
 * <p>Ce ne sont pas deux menus : ce sont deux metiers, avec deux publics. Le
 * moniteur ne connait que les presences ; le gerant tient aussi une
 * comptabilite, et les deux ne s'ouvrent pas le meme jour ni dans le meme etat
 * d'esprit. Les melanger dans une seule barre de navigation aurait donne un
 * menu que personne ne lit en entier.</p>
 */
public enum AppModule {

    PRESENCES("Présences", "Appels, élèves, moniteurs, statistiques", "/"),
    COMPTABILITE("Comptabilité", "Livre des recettes et dépenses, cotisations", "/compta");

    private final String label;
    private final String description;
    private final String home;

    AppModule(String label, String description, String home) {
        this.label = label;
        this.description = description;
        this.home = home;
    }

    public String getLabel() {
        return label;
    }

    public String getDescription() {
        return description;
    }

    /** Ou l'on atterrit en entrant dans ce module. */
    public String getHome() {
        return home;
    }

    /** Tolerante : une valeur inconnue vaut « aucun module choisi ». */
    public static AppModule parse(String nom) {
        if (nom == null || nom.isBlank()) {
            return null;
        }
        for (AppModule module : values()) {
            if (module.name().equals(nom.trim())) {
                return module;
            }
        }
        return null;
    }
}
