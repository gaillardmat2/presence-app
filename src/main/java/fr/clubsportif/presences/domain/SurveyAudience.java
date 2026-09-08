package fr.clubsportif.presences.domain;

/**
 * Qui peut repondre a un sondage.
 *
 * <h2>Le lien public n'est pas une authentification</h2>
 * {@link #PUBLIC} ouvre le formulaire a qui detient le lien — parents,
 * partenaires, anciens membres. C'est ce qui permet d'interroger des gens qui
 * n'ont pas de compte, et c'est ce que font les formulaires du commerce. Mais un
 * lien se transfere : un sondage public ne sait pas qui repond, ne peut pas
 * empecher deux reponses de la meme personne, et ne peut donc pas etre
 * nominatif.
 *
 * <h2>Le sondage interne sait qui a repondu</h2>
 * {@link #CONNECTES} demande un compte de l'application. Deux reponses de la
 * meme personne sont refusees, et la liste de ceux qui n'ont pas encore repondu
 * existe — meme quand le sondage est anonyme, parce que la participation est
 * enregistree separement de la reponse.
 */
public enum SurveyAudience {

    CONNECTES("Moniteurs connectés",
            "Un compte de l'application est demandé. Une seule réponse par personne."),
    PUBLIC("Lien public",
            "Ouvert à qui reçoit le lien, sans compte. Toujours anonyme.");

    private final String label;
    private final String description;

    SurveyAudience(String label, String description) {
        this.label = label;
        this.description = description;
    }

    public String getLabel() {
        return label;
    }

    public String getDescription() {
        return description;
    }

    public static SurveyAudience parse(String nom) {
        if (nom == null || nom.isBlank()) {
            return null;
        }
        for (SurveyAudience audience : values()) {
            if (audience.name().equals(nom.trim())) {
                return audience;
            }
        }
        return null;
    }
}
