package fr.clubsportif.presences.domain;

/**
 * L'etat d'un sondage.
 *
 * <h2>Trois etats, et une porte a sens unique</h2>
 * Un brouillon se modifie librement : personne ne l'a vu. Une fois OUVERT, il
 * accepte des reponses, et ses questions ne bougent plus — changer une question
 * apres coup rendrait incomparables les reponses deja donnees. FERME ne repond
 * plus, mais se relit et s'exporte.
 *
 * <p>Rouvrir un sondage ferme est permis : c'est le cas de la date limite qu'on
 * repousse d'une semaine. Revenir au brouillon ne l'est pas, tant qu'une
 * reponse existe.</p>
 */
public enum SurveyStatus {

    BROUILLON("Brouillon", "Se modifie librement, personne ne peut y répondre"),
    OUVERT("Ouvert", "Accepte les réponses ; les questions ne bougent plus"),
    FERME("Fermé", "N'accepte plus de réponse ; se relit et s'exporte");

    private final String label;
    private final String description;

    SurveyStatus(String label, String description) {
        this.label = label;
        this.description = description;
    }

    public String getLabel() {
        return label;
    }

    public String getDescription() {
        return description;
    }

    public static SurveyStatus parse(String nom) {
        if (nom == null || nom.isBlank()) {
            return null;
        }
        for (SurveyStatus statut : values()) {
            if (statut.name().equals(nom.trim())) {
                return statut;
            }
        }
        return null;
    }
}
