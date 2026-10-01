package fr.clubsportif.presences.service;

import fr.clubsportif.presences.domain.Belt;
import fr.clubsportif.presences.domain.BeltCategory;
import fr.clubsportif.presences.domain.BeltChange;
import fr.clubsportif.presences.domain.Monitor;
import fr.clubsportif.presences.domain.Student;
import fr.clubsportif.presences.domain.TrainingGroup;
import fr.clubsportif.presences.repository.AlertRepository;
import fr.clubsportif.presences.repository.BeltChangeRepository;
import fr.clubsportif.presences.repository.StudentAttendanceRepository;
import fr.clubsportif.presences.repository.StudentRepository;
import fr.clubsportif.presences.repository.TrainingGroupRepository;
import fr.clubsportif.presences.security.AccessGuard;
import fr.clubsportif.presences.web.form.StudentForm;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.ArrayList;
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
    private final StudentAttendanceRepository attendanceRepository;
    private final AlertRepository alertRepository;
    private final fr.clubsportif.presences.repository.MonitorRepository monitorRepository;
    private final org.springframework.jdbc.core.JdbcTemplate jdbc;

    public StudentService(StudentRepository studentRepository,
                          TrainingGroupRepository groupRepository,
                          AccessGuard guard,
                          PersonService personService,
                          BeltChangeRepository beltChangeRepository,
                          StudentAttendanceRepository attendanceRepository,
                          AlertRepository alertRepository,
                          fr.clubsportif.presences.repository.MonitorRepository monitorRepository,
                          org.springframework.jdbc.core.JdbcTemplate jdbc) {
        this.studentRepository = studentRepository;
        this.groupRepository = groupRepository;
        this.guard = guard;
        this.personService = personService;
        this.beltChangeRepository = beltChangeRepository;
        this.attendanceRepository = attendanceRepository;
        this.alertRepository = alertRepository;
        this.monitorRepository = monitorRepository;
        this.jdbc = jdbc;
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

    /**
     * Inscrit un moniteur comme eleve dans un groupe, d'un seul geste.
     *
     * <h2>Pourquoi ce raccourci</h2>
     * Un moniteur du dimanche qui suit lui-meme le cours du mardi, c'est
     * ordinaire dans un club ou l'on enseigne ce qu'on continue d'apprendre. La
     * manoeuvre existait deja, mais en trois temps : creer une fiche eleve en
     * retapant le nom, puis retrouver cette fiche, puis declarer « c'est la meme
     * personne ». Trois ecrans pour une evidence — et un nom retape, c'est un
     * doublon en puissance.
     *
     * <h2>Ce que la methode ne fait pas</h2>
     * Elle ne redemande pas les jours : ceux du groupe s'appliquent, comme pour
     * toute inscription qui n'en precise pas. Elle ne touche pas au grade : il
     * vit sur la personne, et le rattachement le rend commun aux deux fiches —
     * la ceinture saisie sur la fiche moniteur apparait donc aussitot ici.
     *
     * <p>Tout passe par {@link #create} et {@link PersonService#lier} : les
     * regles du club sur les jours, les gardes d'acces et la reprise d'identite
     * s'appliquent sans etre reecrites. Le tout dans une seule transaction —
     * une fiche eleve creee mais non rattachee serait exactement le doublon
     * qu'on cherche a eviter.</p>
     *
     * @return la fiche eleve, creee ou deja existante
     */
    @Transactional
    public Student inscrireMoniteur(Long groupId, Long monitorId, Monitor auteur) {
        guard.requireGroupAccess(groupId);
        TrainingGroup group = groupRepository.findById(groupId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Groupe introuvable"));
        Monitor moniteur = monitorRepository.findById(monitorId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Moniteur introuvable"));

        // Deja inscrit ici : on rend sa fiche plutot que d'en creer une seconde.
        for (Student deja : personService.studentsOf(moniteur)) {
            if (deja.getGroup() != null && groupId.equals(deja.getGroup().getId())) {
                return deja;
            }
        }

        StudentForm form = new StudentForm();
        form.setGroupId(groupId);
        form.setFirstName(moniteur.getFirstName());
        form.setLastName(moniteur.getLastName());
        form.setStudentEmail(moniteur.getEmail());
        form.setStudentPhone(moniteur.getPhone());
        form.setActive(true);
        // Jours laisses vides : create() prend ceux du groupe, et verifie la
        // repartition du club comme pour n'importe quelle inscription.
        Student student = create(form, auteur);
        personService.lier(student.getId(), monitorId);
        return student;
    }

    /** Les moniteurs du club de ce groupe qui n'y sont pas encore inscrits. */
    @Transactional(readOnly = true)
    public List<Monitor> moniteursInscriptibles(TrainingGroup group) {
        List<Monitor> ouverts = new ArrayList<>();
        for (Monitor moniteur : monitorRepository.findByClubOrderByLastNameAscFirstNameAsc(group.getClub())) {
            boolean deja = false;
            for (Student fiche : personService.studentsOf(moniteur)) {
                if (fiche.getGroup() != null && fiche.getGroup().getId().equals(group.getId())) {
                    deja = true;
                    break;
                }
            }
            if (!deja) {
                ouverts.add(moniteur);
            }
        }
        return ouverts;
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

    /**
     * Annule une desactivation faite par erreur.
     *
     * <p>Desactiver ne touche qu'un drapeau : presences, grades, alertes,
     * photo, coordonnees, cotisations et jours d'entrainement restent en place.
     * Remettre le drapeau rend donc la fiche exactement telle qu'elle etait. Les
     * seances tenues entre-temps ne gagnent pas l'eleve apres coup : il n'y
     * etait pas inscrit, et le registre signe ne se reecrit pas.</p>
     *
     * <p>Un groupe desactive entre-temps n'a plus d'appel : y remettre l'eleve le
     * ferait « actif » dans un groupe qui ne se reunit plus, et invisible
     * partout. Le refus dit quoi faire.</p>
     */
    @Transactional
    public Student reactivate(Long id) {
        Student student = require(id);
        guard.requireGroupAccess(student.getGroup().getId());
        if (student.isActive()) {
            return student;
        }
        if (!student.getGroup().isActive()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Le groupe « " + student.getGroup().getName() + " » est desactive. "
                            + "Reactivez-le d'abord, ou changez l'eleve de groupe depuis sa fiche.");
        }
        student.setActive(true);
        return studentRepository.save(student);
    }

    /** Les eleves retires du groupe, pour pouvoir les y remettre. */
    @Transactional(readOnly = true)
    public List<Student> retiresDuGroupe(TrainingGroup group) {
        return studentRepository.findByGroupAndActiveFalseOrderByLastNameAscFirstNameAsc(group);
    }

    /**
     * Suppression definitive d'un eleve, AVEC son registre de presence.
     *
     * <h2>Ce qui a change</h2>
     * Elle etait refusee des que l'eleve avait une presence ou une alerte, et le
     * refus tombait sur la page d'erreur generale : on ne pouvait supprimer
     * qu'une fiche creee par erreur le jour meme. Le club a tranche — un eleve
     * qui doit partir de l'application part avec son registre. Son historique
     * n'engage ni paie ni convention, a la difference de celui d'un moniteur
     * (voir {@code MonitorService.delete}, qui l'archive au lieu de l'effacer).
     *
     * <h2>Ce qui part avec lui</h2>
     * Ses presences, les alertes qui le concernent (et leurs « vu par »), sa
     * photo, ses passages de grade. Les appels passes comptent donc un eleve de
     * moins, et c'est annonce avant le clic. Sa personne part aussi quand plus
     * rien ne la designe ; elle reste si elle porte un compte moniteur, une
     * autre fiche, ou une cotisation au livre — le livre du club ne perd pas une
     * recette parce qu'un membre est parti.
     *
     * <p>Reservee au gerant du club, et non plus a tout encadrant du groupe :
     * tant qu'elle ne pouvait effacer que des fiches vides, la nuance comptait
     * peu ; maintenant qu'elle efface un historique, elle compte. Pour faire
     * sortir un eleve du groupe en gardant sa trace, il y a « Desactiver ».</p>
     */
    @Transactional
    public void delete(Long id) {
        Student student = require(id);
        guard.requireClubAccess(student.getGroup().getClub().getId());

        fr.clubsportif.presences.domain.Person personne = student.getPerson();

        // Enfants d'abord : ces deux tables designent l'eleve sans « on
        // delete », et la suppression de la fiche tomberait sur leur cle.
        // alert_popup_seen suit les alertes en cascade ; belt_change et
        // student_photo suivent la fiche.
        jdbc.update("delete from student_attendance where student_id = ?", id);
        jdbc.update("delete from alert where student_id = ?", id);
        // La cotisation suit l'eleve, sauf s'il reste moniteur : c'est alors
        // la meme personne, et elle doit toujours sa cotisation. Detacher la
        // fiche avant la suppression, sinon la cascade emporte le paiement.
        if (personne != null && resteMoniteur(personne.getId())) {
            jdbc.update("update cotisation_payee set student_id = null where student_id = ?", id);
        }
        studentRepository.delete(student);
        studentRepository.flush();

        if (personne != null && personneOrpheline(personne.getId())) {
            jdbc.update("delete from person where id = ?", personne.getId());
        }
    }

    /** La personne a encore un compte moniteur : sa cotisation ne part pas avec l'eleve. */
    private boolean resteMoniteur(Long personId) {
        Long compte = jdbc.queryForObject(
                "select count(*) from monitor where person_id = ?", Long.class, personId);
        return compte != null && compte > 0;
    }

    /**
     * Plus rien ne designe cette personne : ni compte moniteur, ni autre fiche
     * d'eleve, ni cotisation inscrite au livre, ni cotisation cochee.
     */
    private boolean personneOrpheline(Long personId) {
        Long compte = jdbc.queryForObject("""
                select (select count(*) from monitor where person_id = ?)
                     + (select count(*) from student where person_id = ?)
                     + (select count(*) from cash_entry where person_id = ?)
                     + (select count(*) from cotisation_payee where person_id = ?)
                """, Long.class, personId, personId, personId, personId);
        return compte != null && compte == 0;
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
     * <p>Tout moniteur du groupe y a droit : c'est lui qui assiste au passage.
     * L'ecriture elle-meme part sur la <strong>personne</strong>, car une
     * ceinture appartient a quelqu'un et non a une inscription — la fiche
     * moniteur de la meme personne affichera donc le meme grade.</p>
     */
    @Transactional
    public Student setBelt(Long id, BeltCategory categorie, Belt grade, Monitor author) {
        Student student = require(id);
        guard.requireEditBelt(student.getGroup().getId());
        personService.ensureFor(student);
        personService.setBelt(student.getPerson(), categorie, grade, author, student);
        return studentRepository.save(student);
    }

    /** Le parcours de l'eleve, du plus recent au plus ancien. */
    @Transactional(readOnly = true)
    public List<BeltChange> beltHistory(Student student) {
        if (student.getPerson() != null) {
            return personService.beltHistory(student.getPerson());
        }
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
