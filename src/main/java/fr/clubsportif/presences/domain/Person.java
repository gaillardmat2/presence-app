package fr.clubsportif.presences.domain;

import jakarta.persistence.*;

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

    /**
     * L'adresse postale, en une ligne. Elle ne sert pas a joindre quelqu'un —
     * le telephone et le courriel s'en chargent — mais a le <strong>nommer dans
     * un contrat</strong> : la convention de volontariat designe ses deux
     * parties par leur adresse, et c'est la seule raison pour laquelle cette
     * colonne existe. Facultative : sans elle, la ligne disparait de la
     * convention plutot que d'y laisser un trou.
     */
    @Column(length = 250)
    private String address;

    /**
     * Cursus suivi et grade. Ils sont ici, sur la personne, et non sur
     * l'inscription : une ceinture appartient a quelqu'un, pas a un dossier. Ce
     * n'est pas une preference d'architecture — c'est ce qui rend verifiable la
     * regle « encadrer en semaine suppose la ceinture noire », qu'un moniteur
     * soit inscrit comme eleve ou non.
     */
    @Enumerated(EnumType.STRING)
    @Column(name = "belt_category", length = 10)
    private BeltCategory beltCategory;

    @Enumerated(EnumType.STRING)
    @Column(length = 40)
    private Belt belt;

    public boolean hasBelt() {
        return belt != null;
    }

    /**
     * Ceinture noire. Repond « non » quand le grade est inconnu, mais l'appelant
     * doit distinguer les deux cas : ignorer un grade et savoir qu'il n'est pas
     * noir ne justifient pas la meme decision.
     */
    public boolean isBlackBelt() {
        return belt != null && belt.isNoire();
    }

    public String getBeltLabel() {
        if (belt != null) {
            return belt.getLabel();
        }
        return beltCategory == null ? "Grade non renseigne" : "Aucune ceinture enregistree";
    }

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

    // ----------------------------------------------------------- accesseurs

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getFirstName() {
        return firstName;
    }

    public void setFirstName(String firstName) {
        this.firstName = firstName;
    }

    public String getLastName() {
        return lastName;
    }

    public void setLastName(String lastName) {
        this.lastName = lastName;
    }

    public LocalDate getBirthDate() {
        return birthDate;
    }

    public void setBirthDate(LocalDate birthDate) {
        this.birthDate = birthDate;
    }

    public String getPhone() {
        return phone;
    }

    public void setPhone(String phone) {
        this.phone = phone;
    }

    public String getEmail() {
        return email;
    }

    public void setEmail(String email) {
        this.email = email;
    }

    public String getAddress() {
        return address;
    }

    public void setAddress(String address) {
        this.address = address;
    }

    public BeltCategory getBeltCategory() {
        return beltCategory;
    }

    public void setBeltCategory(BeltCategory beltCategory) {
        this.beltCategory = beltCategory;
    }

    public Belt getBelt() {
        return belt;
    }

    public void setBelt(Belt belt) {
        this.belt = belt;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }
}
