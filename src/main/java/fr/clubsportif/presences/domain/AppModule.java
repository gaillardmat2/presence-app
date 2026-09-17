package fr.clubsportif.presences.domain;

/**
 * Les applications que ce logiciel abrite.
 *
 * <p>Ce ne sont pas des menus : ce sont des metiers, avec des publics
 * differents. Le moniteur ne connait que les presences ; le gerant tient aussi
 * une comptabilite et interroge ses membres, et ces choses ne s'ouvrent pas le
 * meme jour ni dans le meme etat d'esprit. Les melanger dans une seule barre de
 * navigation aurait donne un menu que personne ne lit en entier.</p>
 *
 * <p>Ajouter un module se fait ici et nulle part ailleurs : l'en-tete, le
 * choix d'entree et la bascule lisent tous cette liste. Une condition qui
 * enumererait les modules ailleurs serait condamnee a oublier le suivant — et
 * c'est deja arrive une fois, au bouton d'administration.</p>
 */
public enum AppModule {

    PRESENCES("Présences", "Appels, élèves, moniteurs, statistiques", "/presences"),
    COMPTABILITE("Comptabilité", "Livre des recettes et dépenses, cotisations", "/compta"),
    SONDAGES("Sondages", "Questionnaires aux membres, aux parents, à l'équipe", "/sondages"),
    COURS("Cours", "Techniques, séances générées, retours après le cours", "/cours");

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

    /**
     * Ou l'on atterrit en entrant dans ce module.
     *
     * <p>Les presences ont leur propre adresse, {@code /presences}, et non la
     * racine : depuis que la racine affiche le choix des applications, y
     * renvoyer aurait fait tourner en rond — le choix menant au choix.</p>
     */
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
