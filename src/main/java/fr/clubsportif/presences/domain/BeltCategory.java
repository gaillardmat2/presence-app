package fr.clubsportif.presences.domain;

/**
 * Enfant ou adulte. Ce n'est pas un age : c'est le cursus de grades suivi.
 *
 * <p>Les deux progressions n'ont ni les memes ceintures ni le meme nombre
 * d'etapes — celle des enfants passe par des barrettes, celle des adultes va du
 * blanc au noir. Un eleve peut changer de cursus, en montant chez les adultes ou
 * parce qu'on s'est trompe au depart ; c'est pourquoi cela se modifie.</p>
 */
public enum BeltCategory {

    ENFANT("Enfant"),
    ADULTE("Adulte");

    private final String label;

    BeltCategory(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }
}
