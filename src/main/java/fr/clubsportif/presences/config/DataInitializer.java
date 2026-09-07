package fr.clubsportif.presences.config;

import fr.clubsportif.presences.domain.*;
import fr.clubsportif.presences.repository.*;
import fr.clubsportif.presences.service.PersonService;
import fr.clubsportif.presences.service.SettingsService;
import fr.clubsportif.presences.service.SessionCalendar;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

/**
 * Amorcage de la base :
 *  - parametres systeme par defaut ;
 *  - un premier compte sysadmin si la base est vide, sans quoi personne ne
 *    pourrait se connecter ;
 *  - un jeu de donnees de demonstration en profil dev.
 */
@Component
public class DataInitializer implements CommandLineRunner {

    private static final Logger log = LoggerFactory.getLogger(DataInitializer.class);

    private final ClubRepository clubRepository;
    private final TrainingGroupRepository groupRepository;
    private final MonitorRepository monitorRepository;
    private final StudentRepository studentRepository;
    private final TrainingSessionRepository sessionRepository;
    private final StudentAttendanceRepository attendanceRepository;
    private final AlertRecipientRepository recipientRepository;
    private final SettingsService settingsService;
    private final PasswordEncoder passwordEncoder;
    private final SessionCalendar calendar;
    private final PersonService personService;

    @Value("${presences.demo-data:false}")
    private boolean demoData;

    @Value("${presences.bootstrap.email:admin@exemple.fr}")
    private String bootstrapEmail;

    @Value("${presences.bootstrap.password:ChangezMoi2026!}")
    private String bootstrapPassword;

    public DataInitializer(ClubRepository clubRepository,
                           TrainingGroupRepository groupRepository,
                           MonitorRepository monitorRepository,
                           StudentRepository studentRepository,
                           TrainingSessionRepository sessionRepository,
                           StudentAttendanceRepository attendanceRepository,
                           AlertRecipientRepository recipientRepository,
                           SettingsService settingsService,
                           PasswordEncoder passwordEncoder,
                           SessionCalendar calendar,
                           PersonService personService) {
        this.clubRepository = clubRepository;
        this.groupRepository = groupRepository;
        this.monitorRepository = monitorRepository;
        this.studentRepository = studentRepository;
        this.sessionRepository = sessionRepository;
        this.attendanceRepository = attendanceRepository;
        this.recipientRepository = recipientRepository;
        this.settingsService = settingsService;
        this.passwordEncoder = passwordEncoder;
        this.calendar = calendar;
        this.personService = personService;
    }

    @Override
    @Transactional
    public void run(String... args) {
        settingsService.initDefaults();

        if (monitorRepository.count() > 0) {
            return;
        }

        Club club = new Club();
        club.setName(demoData ? "AS Montmartre" : "Club a renommer");
        club.setCity(demoData ? "Paris 18e" : null);
        club.setContactEmail(bootstrapEmail);

        // Le premier club part avec les jours et la repartition historiques du
        // projet. Ce n'est plus une regle, c'est un point de depart : un
        // administrateur les change sur la fiche du club, y compris pour ouvrir
        // le jeudi. Un club sans jour n'aurait aucune seance possible, et
        // l'ecran d'appel s'ouvrirait sur une erreur des le premier demarrage.
        club.setTrainingDays("SUNDAY,TUESDAY,SATURDAY");
        club.setTrackAName("Dimanche");
        club.setTrackADays("SUNDAY");
        club.setTrackBName("Semaine");
        club.setTrackBDays("TUESDAY,SATURDAY");
        clubRepository.save(club);

        Monitor sysadmin = new Monitor();
        sysadmin.setFirstName("Administrateur");
        sysadmin.setLastName("Systeme");
        sysadmin.setEmail(bootstrapEmail.toLowerCase());
        // Le role systeme ne depend d'aucun club ; l'appartenance sert a lui
        // donner un point de depart dans l'application.
        sysadmin.setSysadmin(true);
        sysadmin.join(club).setRole(Role.CLUB_ADMIN);
        sysadmin.setPasswordHash(passwordEncoder.encode(bootstrapPassword));
        // Une identite des le depart : sans elle, le compte d'amorcage serait le
        // seul de la base a ne pas en avoir, et le rattachement a une fiche
        // eleve n'aurait rien a quoi s'accrocher tant qu'on ne l'a pas modifie.
        personService.ensureFor(sysadmin);
        monitorRepository.save(sysadmin);

        log.warn("=====================================================================");
        log.warn(" Premier demarrage : compte administrateur cree");
        log.warn("   e-mail        : {}", sysadmin.getEmail());
        log.warn("   mot de passe  : {}", bootstrapPassword);
        log.warn(" Changez ce mot de passe des la premiere connexion.");
        log.warn("=====================================================================");

        if (demoData) {
            seedDemo(club, sysadmin);
        }
    }

    private void seedDemo(Club club, Monitor sysadmin) {
        TrainingGroup dauphins = group(club, "Dauphins 3", "Bassin 1", LocalTime.of(10, 0), LocalTime.of(11, 0));
        TrainingGroup perf = group(club, "Perfectionnement", "Bassin 2", LocalTime.of(11, 0), LocalTime.of(12, 30));

        Monitor karim = monitor(club, dauphins, "Karim", "Belhadj", "karim@exemple.fr", Role.MONITOR);
        Monitor sarah = monitor(club, dauphins, "Sarah", "Lemoine", "sarah@exemple.fr", Role.CLUB_ADMIN);
        Monitor thomas = monitor(club, perf, "Thomas", "Riquier", "thomas@exemple.fr", Role.MONITOR);

        dauphins.setResponsibleMonitor(karim);
        perf.setResponsibleMonitor(thomas);
        groupRepository.save(dauphins);
        groupRepository.save(perf);

        Student lina = student(dauphins, "Lina", "Bouchard", LocalDate.of(2015, 3, 12),
                "Sophie Bouchard", "0612345678", "sophie.bouchard@exemple.fr");
        Student noe = student(dauphins, "Noe", "Fontaine", LocalDate.of(2016, 7, 4),
                "Claire Fontaine", "0622451109", null);
        // Amir n'a aucune coordonnee : il declenchera la pop-up de completion.
        Student amir = student(dauphins, "Amir", "Kessai", LocalDate.of(2015, 1, 19), null, null, null);
        Student jade = student(dauphins, "Jade", "Moreau", LocalDate.of(2015, 9, 28),
                "Julien Moreau", "0644901276", null);
        student(perf, "Tom", "Vasseur", LocalDate.of(2014, 5, 2), "Anne Vasseur", "0687554021", null);

        AlertRecipient bureau = new AlertRecipient();
        bureau.setClub(club);
        bureau.setLabel("Bureau du club");
        bureau.setEmail("bureau@exemple.fr");
        recipientRepository.save(bureau);

        // Trois dimanches valides : Amir absent partout, ce qui declenche une alerte
        // au premier recalcul. Les autres eleves sont presents.
        List<LocalDate> seances = calendar.lastSessions(dauphins, LocalDate.now(), 3);
        for (LocalDate date : seances) {
            TrainingSession session = new TrainingSession();
            session.setGroup(dauphins);
            session.setDate(date);
            session.setStatus(SessionStatus.VALIDATED);
            session.setValidatedBy(karim);
            session.setValidatedAt(java.time.Instant.now());
            sessionRepository.save(session);

            attendance(session, lina, AttendanceStatus.PRESENT, karim);
            attendance(session, noe, AttendanceStatus.PRESENT, karim);
            attendance(session, amir, AttendanceStatus.ABSENT, karim);
            attendance(session, jade, AttendanceStatus.LATE, karim);
        }

        log.info("Jeu de donnees de demonstration cree.");
        log.info("Comptes de test (mot de passe : {}) : {}, {}, {}",
                bootstrapPassword, karim.getEmail(), sarah.getEmail(), thomas.getEmail());
    }

    private TrainingGroup group(Club club, String name, String location, LocalTime start, LocalTime end) {
        TrainingGroup group = new TrainingGroup();
        group.setClub(club);
        group.setName(name);
        group.setLocation(location);
        group.setStartTime(start);
        group.setEndTime(end);
        return groupRepository.save(group);
    }

    private Monitor monitor(Club club, TrainingGroup group, String first, String last, String email, Role role) {
        Monitor monitor = new Monitor();
        monitor.setFirstName(first);
        monitor.setLastName(last);
        monitor.setEmail(email);
        monitor.setPasswordHash(passwordEncoder.encode(bootstrapPassword));

        ClubMembership membership = monitor.join(club);
        membership.setRole(role);
        membership.setGroup(group);
        personService.ensureFor(monitor);
        return monitorRepository.save(monitor);
    }

    private Student student(TrainingGroup group, String first, String last, LocalDate birth,
                            String guardian, String phone, String email) {
        Student student = new Student();
        student.setGroup(group);
        student.setFirstName(first);
        student.setLastName(last);
        student.setBirthDate(birth);
        student.setGuardianName(guardian);
        student.setGuardianPhone(phone);
        student.setGuardianEmail(email);
        personService.ensureFor(student);
        return studentRepository.save(student);
    }

    private void attendance(TrainingSession session, Student student, AttendanceStatus status, Monitor author) {
        StudentAttendance record = new StudentAttendance();
        record.setSession(session);
        record.setStudent(student);
        record.setStatus(status);
        record.setRecordedBy(author);
        attendanceRepository.save(record);
    }
}
