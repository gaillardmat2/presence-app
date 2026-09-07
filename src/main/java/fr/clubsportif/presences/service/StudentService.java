package fr.clubsportif.presences.service;

import fr.clubsportif.presences.domain.Belt;
import fr.clubsportif.presences.domain.BeltCategory;
import fr.clubsportif.presences.domain.BeltChange;
import fr.clubsportif.presences.domain.Monitor;
import fr.clubsportif.presences.domain.Student;
import fr.clubsportif.presences.domain.TrainingGroup;
import fr.clubsportif.presences.repository.BeltChangeRepository;
import fr.clubsportif.presences.repository.StudentRepository;
import fr.clubsportif.presences.repository.TrainingGroupRepository;
import fr.clubsportif.presences.security.AccessGuard;
import fr.clubsportif.presences.web.form.StudentForm;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.List;

/**
 * Gestion des eleves. Un moniteur ne peut agir que dans son groupe ; un
 * administrateur agit partout dans son club, mais uniquement via l'interface
 * d'administration (le controleur applique cette seconde regle).
 */
@Service
public class StudentService {

    private final StudentRepository studentRepository;
    private final TrainingGroupRepository groupRepository;
    private final AccessGuard guard;
    private final PersonService personService;
    private final BeltChangeRepository beltChangeRepository;

    public StudentService(StudentRepository studentRepository,
                          TrainingGroupRepository groupRepository,
                          AccessGuard guard,
                          PersonService personService,
                          BeltChangeRepository beltChangeRepository) {
        this.studentRepository = studentRepository;
        this.groupRepository = groupRepository;
        this.guard = guard;
        this.personService = personService;
        this.beltChangeRepository = beltChangeRepository;
    }

    @Transactional(readOnly = true)
    public List<Student> ofGroup(TrainingGroup group) {
        return studentRepository.findByGroupAndActiveTrueOrderByLastNameAscFirstNameAsc(group);
    }

    @Transactional(readOnly = true)
    public List<Student> allOfGroup(TrainingGroup group) {
        return studentRepository.findByGroupOrderByLastNameAscFirstNameAsc(group);
    }

    @Transactional(readOnly = true)
    public Student require(Long id) {
        return studentRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Eleve introuvable"));
    }

    @Transactional
    public Student create(StudentForm form, Monitor author) {
        guard.requireGroupAccess(form.getGroupId());
        TrainingGroup group = groupRepository.findById(form.getGroupId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Groupe introuvable"));

        Student student = new Student();
        student.setGroup(group);
        student.setCreatedBy(author);
        apply(form, student);
        return studentRepository.save(student);
    }

    @Transactional
    public Student update(Long id, StudentForm form) {
        Student student = require(id);
        guard.requireGroupAccess(student.getGroup().getId());

        // Changement de groupe : ouvert a l'administration, et au moniteur
        // responsable vers un autre groupe de son club.
        if (form.getGroupId() != null && !form.getGroupId().equals(student.getGroup().getId())) {
            guard.requireGroupAssignment(form.getGroupId());
            TrainingGroup target = groupRepository.findById(form.getGroupId())
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Groupe introuvable"));
            student.setGroup(target);
        }
        apply(form, student);
        return studentRepository.save(student);
    }

    /** Desactivation : on garde l'historique de presence. */
    @Transactional
    public void deactivate(Long id) {
        Student student = require(id);
        guard.requireGroupAccess(student.getGroup().getId());
        student.setActive(false);
        studentRepository.save(student);
    }

    @Transactional
    public void reactivate(Long id) {
        Student student = require(id);
        guard.requireGroupAccess(student.getGroup().getId());
        student.setActive(true);
        studentRepository.save(student);
    }

    /**
     * Suppression definitive, reservee a l'administration. Refusee si l'eleve a
     * un historique de presence : on desactive dans ce cas.
     */
    @Transactional
    public void delete(Long id) {
        Student student = require(id);
        guard.requireGroupAccess(student.getGroup().getId());
        studentRepository.delete(student);
    }

    private void apply(StudentForm form, Student student) {
        student.setFirstName(trim(form.getFirstName()));
        student.setLastName(trim(form.getLastName()));
        student.setBirthDate(form.getBirthDate());
        student.setStudentPhone(trim(form.getStudentPhone()));
        student.setStudentEmail(trim(form.getStudentEmail()));
        student.setGuardianName(trim(form.getGuardianName()));
        student.setGuardianPhone(trim(form.getGuardianPhone()));
        student.setGuardianEmail(trim(form.getGuardianEmail()));
        student.setNotes(trim(form.getNotes()));
        student.setActive(form.isActive());

        // En dernier : voir MonitorService.applyIdentity. Une personne creee
        // avant les accesseurs partirait en base avec un nom nul.
        personService.ensureFor(student);
        personService.propager(student.getPerson());

        // La restriction appartient au club, pas au code : ses jours, et sa
        // repartition en deux groupes. Elle est verifiee ici et non dans le
        // formulaire — c'est une regle metier, et un futur ecran ne doit pas
        // pouvoir l'oublier.
        var club = student.getGroup() == null ? null : student.getGroup().getClub();
        var jours = form.daysAsSet();
        if (jours.isEmpty() && club != null) {
            // Rien de coche : on prend les jours du groupe, faute de mieux.
            jours = student.getGroup().getDays();
        }
        if (club != null && !club.acceptsForStudent(jours)) {
            String attendu = club.hasTracks()
                    ? "Un eleve appartient a un seul groupe de jours : " + club.tracksLabel() + "."
                    : "Les jours choisis doivent figurer parmi ceux du club ("
                            + fr.clubsportif.presences.domain.TrainingDays.label(club.getDays()) + ").";
            throw new org.springframework.web.server.ResponseStatusException(
                    org.springframework.http.HttpStatus.BAD_REQUEST, attendu);
        }
        student.setDays(jours);
    }

    /**
     * Renseigne ou corrige le grade d'un eleve.
     *
     * <h2>Le changement de cursus est explicite</h2>
     * Passer un enfant chez les adultes ne convertit pas sa ceinture. Les deux
     * progressions n'ont pas d'equivalence evidente, et une conversion
     * automatique se serait trompee sans que personne ne la valide : le grade
     * est donc redemande, et l'ancien reste visible dans l'historique. Une
     * ceinture d'un cursus qui n'est pas celui declare est refusee — sans quoi
     * une fiche afficherait « ceinture jaune, 2 barrettes » pour un adulte, et
     * l'incoherence ne se verrait nulle part.
     *
     * <h2>Ce qui part dans l'historique</h2>
     * Tout changement, y compris un passage de cursus sans nouveau grade : c'est
     * un evenement du parcours de l'eleve, pas un detail administratif.
     */
    @Transactional
    public Student setBelt(Long id, BeltCategory categorie, Belt grade, Monitor author) {
        Student student = require(id);
        guard.requireEditBelt(student.getGroup().getId());
        appliquerGrade(student, categorie, grade, author);
        return studentRepository.save(student);
    }

    /**
     * Ecrit le grade et note le changement. Partage par le formulaire de fiche
     * et par l'action dediee : deux chemins d'ecriture qui divergeraient
     * finiraient par ne plus valider la meme chose.
     */
    private void appliquerGrade(Student student, BeltCategory categorie, Belt grade, Monitor author) {
        if (grade != null && categorie == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Indiquez d'abord si l'eleve suit le cursus enfant ou adulte.");
        }
        if (grade != null && grade.getCategory() != categorie) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "« " + grade.getLabel() + " » n'appartient pas au cursus "
                            + categorie.getLabel().toLowerCase()
                            + " : choisissez un grade dans la liste de ce cursus.");
        }

        boolean change = student.getBelt() != grade || student.getBeltCategory() != categorie;
        student.setBeltCategory(categorie);
        student.setBelt(grade);

        if (!change) {
            return;
        }
        BeltChange ligne = new BeltChange();
        ligne.setStudent(student);
        ligne.setBelt(grade);
        ligne.setCategory(categorie);
        ligne.setChangedBy(author);
        ligne.setChangedAt(Instant.now());
        beltChangeRepository.save(ligne);
    }

    /** Le parcours de l'eleve, du plus recent au plus ancien. */
    @Transactional(readOnly = true)
    public List<BeltChange> beltHistory(Student student) {
        return beltChangeRepository.findByStudentOrderByChangedAtDesc(student);
    }

    private String trim(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
