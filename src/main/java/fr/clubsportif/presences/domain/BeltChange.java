package fr.clubsportif.presences.domain;

import jakarta.persistence.*;

import java.time.Instant;

/**
 * Un passage de grade.
 *
 * <h2>Pourquoi une ligne plutot qu'un champ</h2>
 * La fiche dit quelle ceinture l'eleve porte ; elle ne dit pas depuis quand, ni
 * qui l'a decide. C'est pourtant la question qu'on se pose au moment d'un
 * nouveau passage — « il l'a depuis combien de temps ? » — et un champ ecrase
 * a chaque modification ne peut pas y repondre.
 *
 * <h2>Ce qui est conserve</h2>
 * Le grade atteint, le cursus a ce moment-la, la date, et l'auteur de la saisie.
 * Un changement de cursus sans changement de ceinture s'y inscrit aussi : le
 * passage chez les adultes est un evenement du parcours, pas un detail
 * administratif.
 */
@Entity
@Table(name = "belt_change")
public class BeltChange {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /**
     * La personne dont c'est le parcours. Le grade lui appartient : deux fiches
     * eleve de la meme personne partagent donc un seul historique.
     */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "person_id")
    private Person person;

    /**
     * La fiche eleve d'ou venait la saisie, quand il y en avait une. Facultative
     * depuis que le grade a rejoint la personne : un moniteur sans inscription
     * a un parcours, lui aussi.
     */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "student_id")
    private Student student;

    /** Nul quand la ligne enregistre un changement de cursus sans grade choisi. */
    @Enumerated(EnumType.STRING)
    @Column(length = 40)
    private Belt belt;

    @Enumerated(EnumType.STRING)
    @Column(name = "belt_category", length = 10)
    private BeltCategory category;

    @Column(name = "changed_at", nullable = false)
    private Instant changedAt = Instant.now();

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "changed_by_id")
    private Monitor changedBy;

    public String getLabel() {
        if (belt == null) {
            return category == null ? "Grade retire" : "Passage en cursus " + category.getLabel().toLowerCase();
        }
        return belt.getLabel();
    }

    // ----------------------------------------------------------- accesseurs

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public Person getPerson() {
        return person;
    }

    public void setPerson(Person person) {
        this.person = person;
    }

    public Student getStudent() {
        return student;
    }

    public void setStudent(Student student) {
        this.student = student;
    }

    public Belt getBelt() {
        return belt;
    }

    public void setBelt(Belt belt) {
        this.belt = belt;
    }

    public BeltCategory getCategory() {
        return category;
    }

    public void setCategory(BeltCategory category) {
        this.category = category;
    }

    public Instant getChangedAt() {
        return changedAt;
    }

    public void setChangedAt(Instant changedAt) {
        this.changedAt = changedAt;
    }

    public Monitor getChangedBy() {
        return changedBy;
    }

    public void setChangedBy(Monitor changedBy) {
        this.changedBy = changedBy;
    }
}
