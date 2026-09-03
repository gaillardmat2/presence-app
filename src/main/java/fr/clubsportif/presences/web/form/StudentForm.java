package fr.clubsportif.presences.web.form;

import fr.clubsportif.presences.domain.Student;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import lombok.Getter;
import lombok.Setter;
import org.springframework.format.annotation.DateTimeFormat;

import java.time.LocalDate;

@Getter
@Setter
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
        return form;
    }
}
