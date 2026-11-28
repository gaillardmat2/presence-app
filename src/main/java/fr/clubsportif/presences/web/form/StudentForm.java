package fr.clubsportif.presences.web.form;

import fr.clubsportif.presences.domain.Student;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import org.springframework.format.annotation.DateTimeFormat;

import java.time.LocalDate;

public class StudentForm {

    private Long id;

    private Long groupId;

    @NotBlank(message = "Le prenom est obligatoire")
    private String firstName;

    @NotBlank(message = "Le nom est obligatoire")
    private String lastName;

    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
    private LocalDate birthDate;

    private String studentPhone;

    @Email(message = "Adresse e-mail invalide")
    private String studentEmail;

    private String guardianName;

    private String guardianPhone;

    @Email(message = "Adresse e-mail invalide")
    private String guardianEmail;

    private String notes;

    private boolean active = true;

    /**
     * Le grade a l'inscription, saisi une seule fois : a la creation de la
     * fiche. Ensuite, c'est la carte « Grade » qui s'en charge, parce qu'elle
     * tient l'historique des passages — ce qu'un champ de formulaire ne sait pas
     * faire.
     *
     * <p>Des chaines, et non des enumerations : une valeur inconnue vaut « rien
     * saisi » plutot qu'une erreur de liaison qui rejetterait toute
     * l'inscription pour un choix de ceinture. Le cursus n'est ici qu'un filtre
     * d'affichage — la ceinture porte le sien, et c'est elle qui decide.</p>
     */
    private String beltCategory;

    private String belt;

    /**
     * Jours d'entrainement coches. Une liste de noms de {@link java.time.DayOfWeek},
     * telle que la rend un groupe de cases a cocher.
     */
    private java.util.List<String> days = new java.util.ArrayList<>();

    public java.util.Set<java.time.DayOfWeek> daysAsSet() {
        java.util.Set<java.time.DayOfWeek> jours = new java.util.LinkedHashSet<>();
        for (String nom : days) {
            for (java.time.DayOfWeek jour : fr.clubsportif.presences.domain.TrainingDays.ALLOWED) {
                if (jour.name().equals(nom)) {
                    jours.add(jour);
                }
            }
        }
        return jours;
    }

    public boolean hasDay(String nom) {
        return days.contains(nom);
    }


    public static StudentForm of(Student student) {
        StudentForm form = new StudentForm();
        form.setId(student.getId());
        form.setGroupId(student.getGroup() == null ? null : student.getGroup().getId());
        form.setFirstName(student.getFirstName());
        form.setLastName(student.getLastName());
        form.setBirthDate(student.getBirthDate());
        form.setStudentPhone(student.getStudentPhone());
        form.setStudentEmail(student.getStudentEmail());
        form.setGuardianName(student.getGuardianName());
        form.setGuardianPhone(student.getGuardianPhone());
        form.setGuardianEmail(student.getGuardianEmail());
        form.setNotes(student.getNotes());
        form.setActive(student.isActive());
        form.setDays(new java.util.ArrayList<>(
                student.getDays().stream().map(Enum::name).toList()));
        return form;
    }

    // ----------------------------------------------------------- accesseurs

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public Long getGroupId() {
        return groupId;
    }

    public void setGroupId(Long groupId) {
        this.groupId = groupId;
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

    public String getStudentPhone() {
        return studentPhone;
    }

    public void setStudentPhone(String studentPhone) {
        this.studentPhone = studentPhone;
    }

    public String getStudentEmail() {
        return studentEmail;
    }

    public void setStudentEmail(String studentEmail) {
        this.studentEmail = studentEmail;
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

    public boolean isActive() {
        return active;
    }

    public void setActive(boolean active) {
        this.active = active;
    }

    public String getBeltCategory() {
        return beltCategory;
    }

    public void setBeltCategory(String beltCategory) {
        this.beltCategory = beltCategory;
    }

    public String getBelt() {
        return belt;
    }

    public void setBelt(String belt) {
        this.belt = belt;
    }

    public java.util.List<String> getDays() {
        return days;
    }

    public void setDays(java.util.List<String> days) {
        this.days = days;
    }
}
