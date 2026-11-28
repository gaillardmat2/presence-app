package fr.clubsportif.presences.domain;

import jakarta.persistence.*;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;

import java.time.Instant;
import java.time.LocalDate;

/**
 * Un eleve, rattache a un seul groupe. Les coordonnees sont facultatives a la
 * creation : l'application demande leur completion quand une alerte survient.
 */
@Entity
@Table(name = "student")
public class Student {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "group_id", nullable = false)
    private TrainingGroup group;

    /**
     * La personne inscrite. C'est elle qui porte l'identite ; cette fiche ne
     * porte que l'inscription — le groupe, les jours, le responsable legal.
     * Deux fiches qui pointent la meme personne sont la meme personne : c'est
     * ainsi qu'une monitrice du dimanche peut etre eleve du mardi sans exister
     * deux fois.
     *
     * <p>Nullable, pour qu'une sauvegarde anterieure se restaure telle quelle ;
     * les accesseurs retombent alors sur les colonnes de la fiche.</p>
     */
    @ManyToOne(fetch = FetchType.EAGER)
    @JoinColumn(name = "person_id")
    private Person person;

    /**
     * Recopiees depuis la personne, qui fait autorite. Elles restent la parce
     * que des requetes trient encore dessus : voir la note equivalente sur
     * {@link Monitor}.
     */
    @NotBlank(message = "Le prenom est obligatoire")
    @Column(name = "first_name", nullable = false, length = 80)
    private String firstName;

    @NotBlank(message = "Le nom est obligatoire")
    @Column(name = "last_name", nullable = false, length = 80)
    private String lastName;

    @Column(name = "birth_date")
    private LocalDate birthDate;

    @Column(name = "student_phone", length = 40)
    private String studentPhone;

    @Email(message = "Adresse e-mail invalide")
    @Column(name = "student_email", length = 180)
    private String studentEmail;

    public String getFirstName() {
        return person != null ? person.getFirstName() : firstName;
    }

    public void setFirstName(String valeur) {
        this.firstName = valeur;
        if (person != null) {
            person.setFirstName(valeur);
        }
    }

    public String getLastName() {
        return person != null ? person.getLastName() : lastName;
    }

    public void setLastName(String valeur) {
        this.lastName = valeur;
        if (person != null) {
            person.setLastName(valeur);
        }
    }

    public LocalDate getBirthDate() {
        return person != null ? person.getBirthDate() : birthDate;
    }

    public void setBirthDate(LocalDate valeur) {
        this.birthDate = valeur;
        if (person != null) {
            person.setBirthDate(valeur);
        }
    }

    public String getStudentPhone() {
        return person != null ? person.getPhone() : studentPhone;
    }

    public void setStudentPhone(String valeur) {
        this.studentPhone = valeur;
        if (person != null) {
            person.setPhone(valeur);
        }
    }

    public String getStudentEmail() {
        return person != null ? person.getEmail() : studentEmail;
    }

    public void setStudentEmail(String valeur) {
        this.studentEmail = valeur;
        if (person != null) {
            person.setEmail(valeur);
        }
    }

    /** Recopie l'identite de la personne. Voir {@link Monitor#reprendreIdentite()}. */
    /**
     * La valeur reellement ecrite dans la colonne de la fiche, sans passer par
     * la personne. C'est elle que voient les tris SQL — et c'est donc elle
     * qu'il faut regarder pour verifier que la recopie a bien eu lieu.
     */
    public String nomEnColonne() {
        return lastName;
    }

    public String prenomEnColonne() {
        return firstName;
    }

    public void reprendreIdentite() {
        if (person != null) {
            this.firstName = person.getFirstName();
            this.lastName = person.getLastName();
            this.birthDate = person.getBirthDate();
            this.studentPhone = person.getPhone();
            this.studentEmail = person.getEmail();
            this.belt = person.getBelt();
            this.beltCategory = person.getBeltCategory();
        }
    }

    @Column(name = "guardian_name", length = 160)
    private String guardianName;

    @Column(name = "guardian_phone", length = 40)
    private String guardianPhone;

    @Email(message = "Adresse e-mail invalide")
    @Column(name = "guardian_email", length = 180)
    private String guardianEmail;

    /**
     * Cursus suivi : enfant ou adulte. Nul tant que personne ne l'a renseigne —
     * « on ne sait pas » et « enfant » sont deux etats differents, et poser un
     * defaut les confondrait.
     */
    @Enumerated(EnumType.STRING)
    @Column(name = "belt_category", length = 10)
    private BeltCategory beltCategory;

    /**
     * Grade actuel. Toujours du meme cursus que {@link #beltCategory} : le
     * service le verifie, car une ceinture jaune-barrettes chez un adulte
     * n'aurait aucun sens et personne ne remarquerait l'incoherence sur la
     * fiche.
     */
    @Enumerated(EnumType.STRING)
    @Column(length = 40)
    private Belt belt;

    /**
     * Le grade fait autorite sur la personne — une ceinture appartient a
     * quelqu'un, pas a une inscription. Les colonnes de la fiche restent
     * ecrites en parallele, pour qu'une sauvegarde reste lisible seule.
     */
    public Belt getBelt() {
        return person != null ? person.getBelt() : belt;
    }

    public void setBelt(Belt valeur) {
        this.belt = valeur;
        if (person != null) {
            person.setBelt(valeur);
        }
    }

    public BeltCategory getBeltCategory() {
        return person != null ? person.getBeltCategory() : beltCategory;
    }

    public void setBeltCategory(BeltCategory valeur) {
        this.beltCategory = valeur;
        if (person != null) {
            person.setBeltCategory(valeur);
        }
    }

    /** Le grade a-t-il deja ete attribue ? */
    public boolean hasBelt() {
        return getBelt() != null;
    }

    /** « Ceinture jaune » ou, faute de mieux, ce qui manque. */
    public String getBeltLabel() {
        Belt grade = getBelt();
        if (grade != null) {
            return grade.getLabel();
        }
        return getBeltCategory() == null ? "Grade non renseigne" : "Aucune ceinture enregistree";
    }

    @Column(length = 500)
    private String notes;

    /**
     * Date de la derniere photo deposee, ou null s'il n'y en a pas.
     *
     * Porte deux roles a elle seule : dire qu'une photo existe, sans lire les
     * octets, et servir de numero de version dans l'URL — ce qui autorise une
     * mise en cache longue tout en invalidant l'image des qu'elle change.
     */
    @Column(name = "photo_updated_at")
    private Instant photoUpdatedAt;

    public boolean hasPhoto() {
        return photoUpdatedAt != null;
    }

    /** Version de l'URL de la photo. */
    public Long getPhotoVersion() {
        return photoUpdatedAt == null ? null : photoUpdatedAt.toEpochMilli();
    }

    /**
     * Jours d'entrainement, en clair : « SUNDAY,SATURDAY ». Voir
     * {@link fr.clubsportif.presences.domain.TrainingDays} pour le format et la
     * regle qui s'y attache.
     */
    @Column(name = "training_days", nullable = false, length = 60)
    private String trainingDays = TrainingDays.DEFAULT;

    public java.util.Set<java.time.DayOfWeek> getDays() {
        return TrainingDays.parse(trainingDays);
    }

    public void setDays(java.util.Set<java.time.DayOfWeek> jours) {
        this.trainingDays = TrainingDays.format(jours);
    }

    /** « dimanche », « mardi et samedi ». */
    public String getDaysLabel() {
        return TrainingDays.label(getDays());
    }

    public boolean trainsOn(java.time.DayOfWeek jour) {
        return getDays().contains(jour);
    }


    @Column(nullable = false)
    private boolean active = true;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "created_by_id")
    private Monitor createdBy;

    public String getFullName() {
        return getFirstName() + " " + getLastName();
    }

    public String getInitials() {
        String prenom = getFirstName();
        String nom = getLastName();
        String a = prenom == null || prenom.isBlank() ? "" : prenom.substring(0, 1);
        String b = nom == null || nom.isBlank() ? "" : nom.substring(0, 1);
        return (a + b).toUpperCase();
    }

    /**
     * Vrai si on sait joindre quelqu'un : un nom de responsable et au moins un
     * moyen de contact, telephone ou e-mail, sur l'eleve ou son responsable.
     */
    public boolean isContactComplete() {
        boolean hasName = guardianName != null && !guardianName.isBlank();
        boolean hasReach = notBlank(guardianPhone) || notBlank(guardianEmail)
                || notBlank(getStudentPhone()) || notBlank(getStudentEmail());
        return hasName && hasReach;
    }

    private boolean notBlank(String value) {
        return value != null && !value.isBlank();
    }

    // ----------------------------------------------------------- accesseurs

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public TrainingGroup getGroup() {
        return group;
    }

    public void setGroup(TrainingGroup group) {
        this.group = group;
    }

    public Person getPerson() {
        return person;
    }

    public void setPerson(Person person) {
        this.person = person;
    }

    public String getGuardianName() {
        return guardianName;
    }

    public void setGuardianName(String guardianName) {
        this.guardianName = guardianName;
    }

    public String getGuardianPhone() {
        return guardianPhone;
    }

    public void setGuardianPhone(String guardianPhone) {
        this.guardianPhone = guardianPhone;
    }

    public String getGuardianEmail() {
        return guardianEmail;
    }

    public void setGuardianEmail(String guardianEmail) {
        this.guardianEmail = guardianEmail;
    }

    public String getNotes() {
        return notes;
    }

    public void setNotes(String notes) {
        this.notes = notes;
    }

    public Instant getPhotoUpdatedAt() {
        return photoUpdatedAt;
    }

    public void setPhotoUpdatedAt(Instant photoUpdatedAt) {
        this.photoUpdatedAt = photoUpdatedAt;
    }

    public String getTrainingDays() {
        return trainingDays;
    }

    public void setTrainingDays(String trainingDays) {
        this.trainingDays = trainingDays;
    }

    public boolean isActive() {
        return active;
    }

    public void setActive(boolean active) {
        this.active = active;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }

    public Monitor getCreatedBy() {
        return createdBy;
    }

    public void setCreatedBy(Monitor createdBy) {
        this.createdBy = createdBy;
    }
}
