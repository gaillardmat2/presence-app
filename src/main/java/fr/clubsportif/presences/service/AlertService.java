package fr.clubsportif.presences.service;

import fr.clubsportif.presences.domain.*;
import fr.clubsportif.presences.repository.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;

/**
 * Regles d'alerte.
 *
 * Un eleve qui n'a pas ete present lors des N dernieres seances validees de son
 * groupe (N = seuil du club, 3 par defaut) declenche :
 *   - une alerte affichee en pop-up au moniteur responsable du groupe,
 *     avec les coordonnees de contact ou une demande de completion ;
 *   - un e-mail aux destinataires definis dans l'administration du club.
 */
@Service
public class AlertService {

    private static final Logger log = LoggerFactory.getLogger(AlertService.class);
    private static final DateTimeFormatter DATE_FR = DateTimeFormatter.ofPattern("dd/MM/yyyy", Locale.FRENCH);

    private final AlertRepository alertRepository;
    private final AlertRecipientRepository recipientRepository;
    private final StudentRepository studentRepository;
    private final MonitorRepository monitorRepository;
    private final TrainingSessionRepository sessionRepository;
    private final StudentAttendanceRepository attendanceRepository;
    private final TrainingGroupRepository groupRepository;
    private final SettingsService settingsService;
    private final MailService mailService;

    public AlertService(AlertRepository alertRepository,
                        AlertRecipientRepository recipientRepository,
                        StudentRepository studentRepository,
                        MonitorRepository monitorRepository,
                        TrainingSessionRepository sessionRepository,
                        StudentAttendanceRepository attendanceRepository,
                        TrainingGroupRepository groupRepository,
                        SettingsService settingsService,
                        MailService mailService) {
        this.alertRepository = alertRepository;
        this.recipientRepository = recipientRepository;
        this.studentRepository = studentRepository;
        this.monitorRepository = monitorRepository;
        this.sessionRepository = sessionRepository;
        this.attendanceRepository = attendanceRepository;
        this.groupRepository = groupRepository;
        this.settingsService = settingsService;
        this.mailService = mailService;
    }

    // ---------------------------------------------------------------- lecture

    @Transactional(readOnly = true)
    public List<Alert> pendingPopups(Monitor monitor) {
        return alertRepository
                .findByTargetMonitorAndPopupDismissedAtIsNullAndResolvedAtIsNullOrderByCreatedAtAsc(monitor);
    }

    @Transactional(readOnly = true)
    public List<Alert> inbox(Monitor monitor) {
        return alertRepository.findByTargetMonitorOrderByCreatedAtDesc(monitor);
    }

    @Transactional(readOnly = true)
    public long unreadCount(Monitor monitor) {
        return alertRepository.countByTargetMonitorAndReadAtIsNull(monitor);
    }

    @Transactional(readOnly = true)
    public List<Alert> clubAlerts(Club club) {
        return alertRepository.findByClubOrderByCreatedAtDesc(club);
    }

    // ------------------------------------------------------------- traitement

    @Transactional
    public void dismissPopup(Long alertId, Monitor monitor) {
        alertRepository.findById(alertId)
                .filter(alert -> alert.getTargetMonitor().getId().equals(monitor.getId()))
                .ifPresent(alert -> {
                    alert.setPopupDismissedAt(Instant.now());
                    if (alert.getReadAt() == null) {
                        alert.setReadAt(Instant.now());
                    }
                });
    }

    @Transactional
    public void markRead(Long alertId, Monitor monitor) {
        alertRepository.findById(alertId)
                .filter(alert -> alert.getTargetMonitor().getId().equals(monitor.getId()))
                .ifPresent(alert -> alert.setReadAt(Instant.now()));
    }

    /** Le moniteur declare avoir contacte la famille : l'alerte est close. */
    @Transactional
    public void resolve(Long alertId, Monitor monitor) {
        alertRepository.findById(alertId)
                .filter(alert -> alert.getTargetMonitor().getId().equals(monitor.getId()))
                .ifPresent(alert -> {
                    Instant now = Instant.now();
                    alert.setResolvedAt(now);
                    if (alert.getReadAt() == null) {
                        alert.setReadAt(now);
                    }
                    if (alert.getPopupDismissedAt() == null) {
                        alert.setPopupDismissedAt(now);
                    }
                });
    }

    // ------------------------------------------------------------- evaluation

    /** Evalue tous les eleves du groupe apres la validation d'une seance. */
    @Transactional
    public void evaluateGroup(TrainingGroup group, LocalDate upTo) {
        List<Student> students = studentRepository.findByGroupAndActiveTrueOrderByLastNameAscFirstNameAsc(group);
        for (Student student : students) {
            evaluateStudent(student, upTo);
        }
    }

    /** Evalue tous les groupes actifs : filet de securite du job hebdomadaire. */
    @Transactional
    public void evaluateAll(LocalDate upTo) {
        for (TrainingGroup group : groupRepository.findByActiveTrueOrderByNameAsc()) {
            evaluateGroup(group, upTo);
        }
    }

    /**
     * Cree une alerte si l'eleve n'a pas ete present lors des N dernieres
     * seances validees de son groupe.
     */
    @Transactional
    public void evaluateStudent(Student student, LocalDate upTo) {
        if (!student.isActive()) {
            return;
        }
        TrainingGroup group = student.getGroup();
        Club club = group.getClub();
        int threshold = settingsService.absenceThreshold(club);
        if (threshold <= 0) {
            return;
        }

        // Seules les seances des jours de l'eleve comptent. Un eleve du mardi
        // n'apparait pas sur la feuille du dimanche : compter ces seances-la le
        // ferait passer pour absent chaque semaine, et l'alerte tomberait sans
        // qu'il ait manque quoi que ce soit.
        List<TrainingSession> considered = sessionRepository.findByGroupOrderByDateDesc(group).stream()
                .filter(session -> student.trainsOn(session.getDate().getDayOfWeek()))
                .filter(session -> session.getStatus() == SessionStatus.VALIDATED)
                .filter(session -> !session.getDate().isAfter(upTo))
                .limit(threshold)
                .toList();

        if (considered.size() < threshold) {
            return;
        }

        for (TrainingSession session : considered) {
            Optional<StudentAttendance> attendance = attendanceRepository.findBySessionAndStudent(session, student);
            boolean present = attendance
                    .map(record -> record.getStatus().isCountsAsPresent())
                    .orElse(false);
            if (present) {
                return;
            }
        }

        raiseRepeatedAbsence(student, group, club, threshold, considered.get(0).getDate());
    }

    private void raiseRepeatedAbsence(Student student, TrainingGroup group, Club club,
                                      int absences, LocalDate triggerDate) {

        boolean alreadyOpen =
                alertRepository.existsByStudentAndTypeAndResolvedAtIsNull(student, AlertType.STUDENT_REPEATED_ABSENCE)
                        || alertRepository.existsByStudentAndTypeAndResolvedAtIsNull(student, AlertType.STUDENT_CONTACT_INCOMPLETE);
        if (alreadyOpen) {
            return;
        }

        Monitor target = resolveTarget(group, club);
        if (target == null) {
            log.warn("Absences repetees de {} : aucun moniteur destinataire pour le groupe {}",
                    student.getFullName(), group.getName());
            return;
        }

        AlertType type = student.isContactComplete()
                ? AlertType.STUDENT_REPEATED_ABSENCE
                : AlertType.STUDENT_CONTACT_INCOMPLETE;

        Alert alert = new Alert();
        alert.setClub(club);
        alert.setType(type);
        alert.setTargetMonitor(target);
        alert.setGroup(group);
        alert.setStudent(student);
        alert.setAbsenceCount(absences);
        alert.setTriggerDate(triggerDate);
        alert.setMessage(student.isContactComplete()
                ? "%s n'a pas ete present lors des %d dernieres seances. Contactez la famille."
                        .formatted(student.getFullName(), absences)
                : "%s n'a pas ete present lors des %d dernieres seances et ses coordonnees sont incompletes. Completez-les pour pouvoir joindre la famille."
                        .formatted(student.getFullName(), absences));
        alert.setEmailSentAt(Instant.now());
        alertRepository.save(alert);

        mailService.sendRepeatedAbsenceAlert(recipientEmails(club, target), student, group, absences);
        log.info("Alerte absences repetees creee pour {} (groupe {}, {} seances)",
                student.getFullName(), group.getName(), absences);
    }

    /** Previent le responsable du groupe qu'un de ses moniteurs sera absent. */
    @Transactional
    public void raiseMonitorAbsence(TrainingSession session, Monitor absentMonitor, String reason) {
        TrainingGroup group = session.getGroup();
        Club club = group.getClub();
        Monitor target = resolveTarget(group, club);
        if (target == null || target.getId().equals(absentMonitor.getId())) {
            // Le responsable declarant sa propre absence : on previent le club par e-mail seulement.
            for (String email : recipientEmails(club, null)) {
                mailService.sendMonitorAbsenceNotice(email, absentMonitor, group,
                        session.getDate().format(DATE_FR), reason);
            }
            return;
        }

        Alert alert = new Alert();
        alert.setClub(club);
        alert.setType(AlertType.MONITOR_ABSENCE);
        alert.setTargetMonitor(target);
        alert.setGroup(group);
        alert.setMonitor(absentMonitor);
        alert.setTriggerDate(session.getDate());
        alert.setMessage("%s sera absent le %s (groupe %s)."
                .formatted(absentMonitor.getFullName(), session.getDate().format(DATE_FR), group.getName()));
        alert.setEmailSentAt(Instant.now());
        alertRepository.save(alert);

        mailService.sendMonitorAbsenceNotice(target.getEmail(), absentMonitor, group,
                session.getDate().format(DATE_FR), reason);
    }

    /** Destinataire des pop-up : le responsable du groupe, sinon un repli raisonnable. */
    private Monitor resolveTarget(TrainingGroup group, Club club) {
        if (group.getResponsibleMonitor() != null) {
            return group.getResponsibleMonitor();
        }
        List<Monitor> groupMonitors = monitorRepository.findByGroupOrderByLastNameAscFirstNameAsc(group);
        if (!groupMonitors.isEmpty()) {
            return groupMonitors.get(0);
        }
        List<Monitor> admins = monitorRepository.findByClubAndRoleInOrderByLastNameAsc(
                club, List.of(Role.CLUB_ADMIN, Role.SYSADMIN));
        return admins.isEmpty() ? null : admins.get(0);
    }

    /** Adresses definies dans l'administration, plus celle du responsable. */
    private List<String> recipientEmails(Club club, Monitor target) {
        Set<String> emails = new LinkedHashSet<>();
        for (AlertRecipient recipient : recipientRepository.findByClubAndActiveTrue(club)) {
            if (recipient.getEmail() != null && !recipient.getEmail().isBlank()) {
                emails.add(recipient.getEmail().trim());
            }
        }
        if (target != null && target.getEmail() != null) {
            emails.add(target.getEmail().trim());
        }
        return new ArrayList<>(emails);
    }
}
