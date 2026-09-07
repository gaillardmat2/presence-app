package fr.clubsportif.presences.domain;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.time.Instant;
import java.time.LocalDate;

/**
 * Une personne. C'est desormais l'identite, et elle ne depend d'aucun role.
 *
 * <h2>Pourquoi elle existe</h2>
 * « Moniteur » et « eleve » sont des roles, pas des identites. La meme personne
 * peut encadrer le dimanche et suivre les cours du mardi ; elle avait alors deux
 * fiches, deux noms a tenir a jour, deux photos, et rien ne disait qu'il
 * s'agissait de la meme. Le nom, la date de naissance et les coordonnees
 * personnelles vivent donc ici ; {@link Monitor} garde ce qui fait un compte
 * — identifiants, rattachements — et {@link Student} ce qui fait une
 * inscription — responsable legal, jours, groupe.
 *
 * <h2>Ce qu'elle ne fait pas</h2>
 * Elle ne donne aucun droit. Se connecter reste l'affaire de {@link Monitor} :
 * une personne elle-meme eleve et monitrice se connecte parce qu'elle est
 * monitrice, pas parce qu'elle existe.
 */
@Entity
@Table(name = "person")
@Getter
@Setter
public class Person {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "first_name", nullable = false, length = 80)
    private String firstName;

    @Column(name = "last_name", nullable = false, length = 80)
    private String lastName;

    @Column(name = "birth_date")
    private LocalDate birthDate;

    @Column(length = 40)
    private String phone;

    /**
     * Adresse personnelle. Ce n'est pas l'identifiant de connexion : celui-ci
     * reste sur {@link Monitor#getEmail()}, ou il porte une contrainte d'unicite
     * et sert a se connecter. Les confondre reviendrait a faire dependre une
     * connexion d'une fiche qu'un administrateur peut modifier.
     */
    @Column(length = 180)
    private String email;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    public String getFullName() {
        return firstName + " " + lastName;
    }

    public String getInitials() {
        String a = firstName == null || firstName.isBlank() ? "" : firstName.substring(0, 1);
        String b = lastName == null || lastName.isBlank() ? "" : lastName.substring(0, 1);
        return (a + b).toUpperCase();
    }

    /**
     * Deux fiches designent-elles vraisemblablement la meme personne ?
     *
     * <p>Le nom seul ne suffit pas — deux homonymes existent, et le pere et le
     * fils portent souvent le meme prenom dans un club. La date de naissance
     * tranche quand elle est connue des deux cotes ; sinon on se contente de
     * signaler la ressemblance, et c'est un humain qui decide.</p>
     */
    public boolean ressembleA(Person autre) {
        if (autre == null || !memeNom(autre)) {
            return false;
        }
        if (birthDate != null && autre.birthDate != null) {
            return birthDate.equals(autre.birthDate);
        }
        return true;
    }

    private boolean memeNom(Person autre) {
        return normalise(firstName).equals(normalise(autre.firstName))
                && normalise(lastName).equals(normalise(autre.lastName));
    }

    private static String normalise(String valeur) {
        return valeur == null ? "" : valeur.trim().toLowerCase();
    }
}
