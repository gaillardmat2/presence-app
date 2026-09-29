package fr.clubsportif.presences.service;

import fr.clubsportif.presences.domain.*;
import fr.clubsportif.presences.repository.*;
import fr.clubsportif.presences.security.AccessGuard;
import fr.clubsportif.presences.web.view.AttendanceSheet;
import fr.clubsportif.presences.web.view.StudentHistory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** Creation des seances, saisie des presences, validation de l'appel. */
@Service
public class AttendanceService {

    private final TrainingSessionRepository sessionRepository;
    private final StudentAttendanceRepository studentAttendanceRepository;
    private final MonitorAttendanceRepository monitorAttendanceRepository;
    private final StudentRepository studentRepository;
    private final MonitorRepository monitorRepository;
    private final SessionCalendar calendar;
    private final AlertService alertService;
    private final AccessGuard guard;
    private final fr.clubsportif.presences.repository.WeekdayPassRepository passRepository;

    public AttendanceService(TrainingSessionRepository sessionRepository,
                             StudentAttendanceRepository studentAttendanceRepository,
                             MonitorAttendanceRepository monitorAttendanceRepository,
                             StudentRepository studentRepository,
                             MonitorRepository monitorRepository,
                             SessionCalendar calendar,
                             AlertService alertService,
                             AccessGuard guard,
                             fr.clubsportif.presences.repository.WeekdayPassRepository passRepository) {
        this.sessionRepository = sessionRepository;
        this.studentAttendanceRepository = studentAttendanceRepository;
        this.monitorAttendanceRepository = monitorAttendanceRepository;
        this.studentRepository = studentRepository;
        this.monitorRepository = monitorRepository;
        this.calendar = calendar;
        this.alertService = alertService;
        this.guard = guard;
        this.passRepository = passRepository;
    }

    // ---------------------------------------------------------------- seances

    @Transactional
    public TrainingSession getOrCreateSession(TrainingGroup group, LocalDate date) {
        if (!calendar.isSessionDay(group, date)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Le groupe " + group.getName() + " ne s'entraine pas le "
                            + TrainingDays.label(date.getDayOfWeek())
                            + " : " + date + " n'est pas un jour de seance");
        }
        return sessionRepository.findByGroupAndDate(group, date).orElseGet(() -> {
            TrainingSession session = new TrainingSession();
            session.setGroup(group);
            session.setDate(date);
            session.setStatus(SessionStatus.PLANNED);
            return sessionRepository.save(session);
        });
    }

    @Transactional(readOnly = true)
    public Optional<TrainingSession> findSession(TrainingGroup group, LocalDate date) {
        return sessionRepository.findByGroupAndDate(group, date);
    }

    @Transactional(readOnly = true)
    public List<TrainingSession> recentSessions(TrainingGroup group) {
        return sessionRepository.findByGroupOrderByDateDesc(group);
    }

    // -------------------------------------------------------------- feuille

    /**
     * Construit la feuille d'appel. Les lignes manquantes sont creees en base
     * pour que la feuille soit toujours complete, y compris apres l'ajout d'un
     * eleve en cours de saison.
     */
    @Transactional
    public AttendanceSheet sheet(TrainingGroup group, LocalDate date) {
        TrainingSession session = getOrCreateSession(group, date);

        // La feuille d'un mardi ne liste que les eleves du mardi. C'est la
        // regle du club — un eleve vient le dimanche, ou en semaine, jamais les
        // deux — et la faire respecter par la composition de la liste vaut
        // mieux que par un refus a la saisie.
        List<Student> students = studentRepository
                .findByGroupAndActiveTrueOrderByLastNameAscFirstNameAsc(group).stream()
                .filter(eleve -> eleve.trainsOn(date.getDayOfWeek()))
                .toList();
        Map<Long, StudentAttendance> byStudent = new HashMap<>();
        for (StudentAttendance record : studentAttendanceRepository.findBySession(session)) {
            byStudent.put(record.getStudent().getId(), record);
        }

        List<AttendanceSheet.StudentRow> studentRows = new ArrayList<>();
        for (Student student : students) {
            StudentAttendance record = byStudent.get(student.getId());
            studentRows.add(new AttendanceSheet.StudentRow(
                    student,
                    record == null ? AttendanceStatus.ABSENT : record.getStatus(),
                    record == null ? null : record.getComment()));
        }

        // Meme principe pour les moniteurs : celui qui encadre le mardi n'a
        // rien a faire sur la feuille du dimanche. Sans declaration, on le
        // garde — mieux vaut une ligne de trop qu'un moniteur absent de la
        // feuille alors qu'il est sur le tapis.
        // « Qui encadre ce groupe » : le rattachement, et les groupes encadres
        // en plus. Un moniteur du dimanche venu tenir le mardi doit figurer sur
        // la feuille du mardi — c'est exactement ce que la question demande.
        List<Monitor> monitors = monitorRepository.findEncadrantsDuGroupe(group).stream()
                .filter(m -> encadreCeJour(m, group, date))
                .toList();
        Map<Long, MonitorAttendance> byMonitor = new HashMap<>();
        for (MonitorAttendance record : monitorAttendanceRepository.findBySession(session)) {
            byMonitor.put(record.getMonitor().getId(), record);
        }

        Long responsibleId = group.getResponsibleMonitor() == null ? null : group.getResponsibleMonitor().getId();
        List<AttendanceSheet.MonitorRow> monitorRows = new ArrayList<>();
        for (Monitor monitor : monitors) {
            MonitorAttendance record = byMonitor.get(monitor.getId());
            // Pas de valeur saisie = absent (comme pour les eleves). Heures
            // encodees + statut absent : on affiche present, coheremment avec
            // la regle d'enregistrement.
            MonitorPresence statut = statutMoniteurAffiche(record);
            monitorRows.add(new AttendanceSheet.MonitorRow(
                    monitor,
                    statut,
                    record == null ? null : record.getReason(),
                    monitor.getId().equals(responsibleId),
                    record != null && record.isDeclaredInAdvance(),
                    record == null ? null : record.getMinutes(),
                    record == null ? "" : record.getDurationLabel()));
        }

        boolean editable = session.getStatus() != SessionStatus.VALIDATED
                && session.getStatus() != SessionStatus.CANCELLED;

        // Appel valide : la saisie est fermee, mais un administrateur systeme
        // peut encore corriger une ligne isolee sans tout rouvrir.
        boolean correctable = session.getStatus() == SessionStatus.VALIDATED
                && guard.canCorrect(group.getId());

        return new AttendanceSheet(session, group, date, studentRows, monitorRows,
                editable, correctable, guard.canReopen(group.getId()),
                guard.canRecordDuration(group.getId()));
    }

    /**
     * Ce moniteur encadre-t-il ce jour-la, dans ce club ?
     *
     * <p>Un laissez-passer accorde pour cette date suffit. Sans cela, quelqu'un
     * autorise a remplacer un mardi n'apparaitrait pas sur la feuille qu'on
     * vient de l'autoriser a tenir — l'autorisation serait accordee et
     * inutilisable.</p>
     */
    private boolean encadreCeJour(Monitor monitor, TrainingGroup group, LocalDate date) {
        if (passRepository.findByMonitorAndGroupAndSessionDate(monitor, group, date)
                .map(fr.clubsportif.presences.domain.WeekdayPass::isGranted)
                .orElse(false)) {
            return true;
        }
        return encadreParSesJours(monitor, group, date);
    }

    private boolean encadreParSesJours(Monitor monitor, TrainingGroup group, LocalDate date) {
        ClubMembership membership = monitor.membershipIn(group.getClub());
        if (membership == null) {
            return true;
        }
        var jours = membership.getDays();
        return jours.isEmpty() || jours.contains(date.getDayOfWeek());
    }

    // ---------------------------------------------------------------- saisie

    @Transactional
    public void setStudentStatus(TrainingSession session, Long studentId, AttendanceStatus status,
                                 String comment, Monitor author) {
        requireEditable(session);
        ecrirePresenceEleve(session, studentId, status, comment, author);

        if (session.getStatus() == SessionStatus.PLANNED) {
            session.setStatus(SessionStatus.IN_PROGRESS);
        }
    }

    /** Ecriture de la ligne, partagee par la saisie et par la correction. */
    private void ecrirePresenceEleve(TrainingSession session, Long studentId, AttendanceStatus status,
                                     String comment, Monitor author) {
        Student student = studentRepository.findById(studentId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Eleve introuvable"));
        if (!student.getGroup().getId().equals(session.getGroup().getId())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Cet eleve n'appartient pas au groupe");
        }

        StudentAttendance record = studentAttendanceRepository.findBySessionAndStudent(session, student)
                .orElseGet(() -> {
                    StudentAttendance created = new StudentAttendance();
                    created.setSession(session);
                    created.setStudent(student);
                    return created;
                });
        record.setStatus(status);
        record.setComment(comment);
        record.setRecordedBy(author);
        record.setRecordedAt(Instant.now());
        studentAttendanceRepository.save(record);
    }

    /**
     * Ce moniteur encadre-t-il ce groupe ? Sinon, on refuse d'ecrire sur sa ligne.
     *
     * <h2>Deux fautes reparees d'un coup</h2>
     * Le test s'ecrivait {@code monitor.getGroup().getId().equals(...)}, et il
     * se trompait deux fois.
     *
     * <p>D'abord, {@code Monitor.getGroup()} rend le groupe de l'appartenance
     * <strong>active</strong> — celle du club que cette personne-la a
     * selectionne <em>pour elle-meme</em>. Une monitrice qui encadre a Ciney et
     * a Namur, et qui avait Namur affiche, ne pouvait pas etre pointee sur la
     * feuille de Ciney : le club choisi par un tiers decidait de ce qu'un autre
     * avait le droit d'ecrire. C'est la meme confusion que celle corrigee dans
     * {@code AccessGuard}, restee ici.</p>
     *
     * <p>Ensuite, depuis qu'un moniteur peut encadrer plusieurs groupes, le
     * rattachement ne repond plus a la question. La feuille est composee par
     * {@code findEncadrantsDuGroupe} : elle listait donc des gens dont elle
     * refusait ensuite la saisie.</p>
     *
     * <p>Le prix etait lourd : {@code applyBatch} est transactionnel, et un
     * seul refus annulait <strong>toute la feuille</strong>, presences des
     * eleves comprises. Valider l'appel d'un groupe dont on n'est pas le
     * moniteur habituel echouait, et la saisie etait perdue.</p>
     */
    private void exigeQuIlEncadre(Monitor monitor, TrainingGroup group) {
        ClubMembership appartenance = group.getClub() == null
                ? null : monitor.membershipIn(group.getClub());
        if (appartenance == null || !appartenance.encadre(group.getId())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    monitor.getFullName() + " n'encadre pas ce groupe");
        }
    }

    @Transactional
    public void setMonitorStatus(TrainingSession session, Long monitorId, MonitorPresence status,
                                 String reason, Monitor author, boolean inAdvance) {
        requireEditable(session);
        Monitor monitor = monitorRepository.findById(monitorId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Moniteur introuvable"));
        exigeQuIlEncadre(monitor, session.getGroup());

        MonitorAttendance record = monitorAttendanceRepository.findBySessionAndMonitor(session, monitor)
                .orElseGet(() -> {
                    MonitorAttendance created = new MonitorAttendance();
                    created.setSession(session);
                    created.setMonitor(monitor);
                    return created;
                });

        // Heures deja encodees : absent (ou non renseigne) passe a present.
        // On ne touche pas aux heures.
        if (aDesHeures(record) && status != MonitorPresence.PRESENT) {
            status = MonitorPresence.PRESENT;
        }

        boolean becomesAbsent = status == MonitorPresence.ABSENT && record.getStatus() != MonitorPresence.ABSENT;

        record.setStatus(status);
        record.setReason(reason);
        record.setDeclaredInAdvance(inAdvance);
        record.setRecordedBy(author);
        record.setRecordedAt(Instant.now());
        monitorAttendanceRepository.save(record);

        if (becomesAbsent) {
            alertService.raiseMonitorAbsence(session, monitor, reason);
        }
    }

    /**
     * Declaration de disponibilite d'un moniteur pour une seance a venir.
     * C'est le point 1 du cahier des charges cote moniteur.
     */
    @Transactional
    public void declareOwnPresence(Monitor monitor, TrainingGroup groupe, LocalDate date,
                                   MonitorPresence status, String reason) {
        if (groupe == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Vous n'etes rattache a aucun groupe : contactez un administrateur");
        }
        TrainingSession session = getOrCreateSession(groupe, date);
        boolean inAdvance = date.isAfter(LocalDate.now());
        setMonitorStatus(session, monitor.getId(), status, reason, monitor, inAdvance);
    }

    /**
     * Encode le temps preste par un moniteur sur cette seance.
     *
     * <p>Le temps suit exactement le sort des presences : il se saisit pendant
     * que la feuille est ouverte, et part avec la validation. Il avait d'abord
     * son propre envoi immediat, utilisable meme sur une seance validee — deux
     * chemins d'ecriture pour une meme ligne, dont l'un plantait. Un seul
     * chemin, un seul bouton.</p>
     *
     * <p>Une valeur nulle ou negative efface le temps : c'est la seule facon de
     * revenir sur une saisie erronee, et elle doit exister.</p>
     */
    @Transactional
    public void setMonitorMinutes(TrainingSession session, Long monitorId, Integer minutes, Monitor author) {
        requireEditable(session);
        guard.requireRecordDuration(session.getGroup().getId());

        Monitor monitor = monitorRepository.findById(monitorId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Moniteur introuvable"));
        exigeQuIlEncadre(monitor, session.getGroup());
        if (minutes != null && minutes > MINUTES_MAX) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Un temps de " + minutes + " minutes n'est pas plausible pour une seance");
        }

        MonitorAttendance record = monitorAttendanceRepository.findBySessionAndMonitor(session, monitor)
                .orElseGet(() -> {
                    MonitorAttendance created = new MonitorAttendance();
                    created.setSession(session);
                    created.setMonitor(monitor);
                    created.setStatus(MonitorPresence.ABSENT);
                    created.setRecordedBy(author);
                    created.setRecordedAt(Instant.now());
                    return created;
                });
        record.setMinutes(minutes == null || minutes <= 0 ? null : minutes);
        // Des heures ecrites forcent present, meme si la ligne etait a absent.
        forcerPresentSiHeures(record);
        monitorAttendanceRepository.save(record);
    }

    /** Douze heures : au-dela, c'est une faute de frappe, pas un stage. */
    private static final int MINUTES_MAX = 720;

    // -------------------------------------------------------- saisie groupee

    private static final String PREFIXE_ELEVE = "eleve_";
    private static final String PREFIXE_MONITEUR = "moniteur_";
    private static final String PREFIXE_DUREE = "duree_";

    /**
     * Ecriture de toute la feuille en un envoi, a la validation ou a
     * l'enregistrement.
     *
     * <p>Le navigateur retient les statuts touches et les poste sous la forme
     * {@code eleve_12=PRESENT} ou {@code moniteur_3=ABSENT}. Les lignes non
     * touchees ne sont pas transmises : elles sont alors completees en
     * <strong>absent</strong> pour toute personne qui figure sur la feuille et
     * n'a pas encore de statut enregistre. Ce n'est pas « hors groupe » : seuls
     * les eleves et moniteurs de cette seance sont concernes.</p>
     *
     * <p>Si un moniteur a des heures encodees, son statut est force a present
     * meme s'il avait ete marque absent.</p>
     *
     * @return le nombre de lignes ecrites
     */
    @Transactional
    public int applyBatch(TrainingSession session, Map<String, String> saisies,
                          Monitor author, boolean inAdvance) {
        requireEditable(session);
        int lignes = 0;
        Map<Long, Integer> temps = new HashMap<>();
        Map<Long, AttendanceStatus> eleves = new HashMap<>();
        Map<Long, MonitorPresence> moniteurs = new HashMap<>();

        for (Map.Entry<String, String> saisie : saisies.entrySet()) {
            String cle = saisie.getKey();
            if (cle.startsWith(PREFIXE_ELEVE)) {
                eleves.put(identifiant(cle, PREFIXE_ELEVE), statutEleve(saisie.getValue()));
            } else if (cle.startsWith(PREFIXE_DUREE)) {
                temps.put(identifiant(cle, PREFIXE_DUREE), minutes(saisie.getValue()));
            } else if (cle.startsWith(PREFIXE_MONITEUR)) {
                moniteurs.put(identifiant(cle, PREFIXE_MONITEUR), statutMoniteur(saisie.getValue()));
            }
        }

        // Heures d'abord : ainsi un statut « absent » poste en meme temps que
        // des heures voit deja le temps et bascule sur present, sans lever
        // d'alerte d'absence a tort.
        for (Map.Entry<Long, Integer> saisie : temps.entrySet()) {
            setMonitorMinutes(session, saisie.getKey(), saisie.getValue(), author);
            lignes++;
        }
        for (Map.Entry<Long, AttendanceStatus> saisie : eleves.entrySet()) {
            setStudentStatus(session, saisie.getKey(), saisie.getValue(), null, author);
            lignes++;
        }
        for (Map.Entry<Long, MonitorPresence> saisie : moniteurs.entrySet()) {
            setMonitorStatus(session, saisie.getKey(), saisie.getValue(), null, author, inAdvance);
            lignes++;
        }

        lignes += completerAbsents(session, author, inAdvance);
        return lignes;
    }

    /**
     * Persiste « absent » pour chaque eleve ou moniteur de la feuille qui n'a
     * encore aucune valeur de presence. N'alerte pas sur les absences moniteur :
     * c'est le defaut d'une case vide, pas une declaration.
     */
    private int completerAbsents(TrainingSession session, Monitor author, boolean inAdvance) {
        TrainingGroup group = session.getGroup();
        LocalDate date = session.getDate();
        int lignes = 0;

        List<Student> eleves = studentRepository
                .findByGroupAndActiveTrueOrderByLastNameAscFirstNameAsc(group).stream()
                .filter(eleve -> eleve.trainsOn(date.getDayOfWeek()))
                .toList();
        for (Student eleve : eleves) {
            if (studentAttendanceRepository.findBySessionAndStudent(session, eleve).isEmpty()) {
                ecrirePresenceEleve(session, eleve.getId(), AttendanceStatus.ABSENT, null, author);
                lignes++;
            }
        }

        List<Monitor> moniteurs = monitorRepository.findEncadrantsDuGroupe(group).stream()
                .filter(m -> encadreCeJour(m, group, date))
                .toList();
        for (Monitor moniteur : moniteurs) {
            MonitorAttendance record = monitorAttendanceRepository
                    .findBySessionAndMonitor(session, moniteur)
                    .orElse(null);
            if (record == null) {
                record = new MonitorAttendance();
                record.setSession(session);
                record.setMonitor(moniteur);
                record.setStatus(MonitorPresence.ABSENT);
                record.setDeclaredInAdvance(inAdvance);
                record.setRecordedBy(author);
                record.setRecordedAt(Instant.now());
                forcerPresentSiHeures(record);
                monitorAttendanceRepository.save(record);
                lignes++;
            } else if (record.getStatus() == null || record.getStatus() == MonitorPresence.UNKNOWN) {
                record.setStatus(MonitorPresence.ABSENT);
                record.setRecordedBy(author);
                record.setRecordedAt(Instant.now());
                forcerPresentSiHeures(record);
                monitorAttendanceRepository.save(record);
                lignes++;
            } else if (forcerPresentSiHeures(record)) {
                monitorAttendanceRepository.save(record);
                lignes++;
            }
        }
        return lignes;
    }

    /** Statut montre sur la feuille : vide = absent ; heures + absent = present. */
    private static MonitorPresence statutMoniteurAffiche(MonitorAttendance record) {
        if (record == null || record.getStatus() == null || record.getStatus() == MonitorPresence.UNKNOWN) {
            return MonitorPresence.ABSENT;
        }
        if (aDesHeures(record) && record.getStatus() == MonitorPresence.ABSENT) {
            return MonitorPresence.PRESENT;
        }
        return record.getStatus();
    }

    private static boolean aDesHeures(MonitorAttendance record) {
        return record != null && record.getMinutes() != null && record.getMinutes() > 0;
    }

    /**
     * Heures encodees ⇒ present. Ne concentre pas les heures ; corrige seulement
     * le statut contradictoire (absent / non renseigne).
     *
     * @return true si le statut a change
     */
    private static boolean forcerPresentSiHeures(MonitorAttendance record) {
        if (!aDesHeures(record) || record.getStatus() == MonitorPresence.PRESENT) {
            return false;
        }
        record.setStatus(MonitorPresence.PRESENT);
        return true;
    }

    /** Vide vaut « effacer », et non zero. */
    private Integer minutes(String valeur) {
        if (valeur == null || valeur.isBlank()) {
            return null;
        }
        try {
            return Integer.valueOf(valeur.trim());
        } catch (NumberFormatException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Temps preste illisible : " + valeur);
        }
    }

    private Long identifiant(String cle, String prefixe) {
        try {
            return Long.valueOf(cle.substring(prefixe.length()));
        } catch (NumberFormatException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Ligne d'appel illisible : " + cle);
        }
    }

    private AttendanceStatus statutEleve(String valeur) {
        try {
            return AttendanceStatus.valueOf(valeur);
        } catch (IllegalArgumentException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Statut d'eleve inconnu : " + valeur);
        }
    }

    private MonitorPresence statutMoniteur(String valeur) {
        try {
            return MonitorPresence.valueOf(valeur);
        } catch (IllegalArgumentException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Statut de moniteur inconnu : " + valeur);
        }
    }

    // ------------------------------------------------------------ validation

    @Transactional
    public void validate(TrainingSession session, Monitor author) {
        requireEditable(session);
        session.setStatus(SessionStatus.VALIDATED);
        session.setValidatedAt(Instant.now());
        session.setValidatedBy(author);
        sessionRepository.save(session);
        alertService.evaluateGroup(session.getGroup(), session.getDate());
    }

    /**
     * Reouverture d'un appel deja valide : les moniteurs du groupe peuvent
     * reprendre la saisie, et devront revalider.
     *
     * Les alertes levees par la validation precedente ne sont pas effacees : la
     * revalidation les recalculera. Les effacer ici laisserait, entre les deux,
     * un groupe sans alerte alors que les absences, elles, sont toujours la.
     */
    @Transactional
    public void reopen(TrainingSession session) {
        guard.requireReopen(session.getGroup().getId());
        session.setStatus(SessionStatus.IN_PROGRESS);
        session.setValidatedAt(null);
        session.setValidatedBy(null);
        sessionRepository.save(session);
    }

    /**
     * Corrige la presence d'un seul eleve sur un appel valide, sans le rouvrir.
     *
     * La seance reste validee : aucun moniteur n'a a reprendre quoi que ce soit.
     * Les alertes sont recalculees dans la foulee, car un statut qui change peut
     * en lever une ou en retirer le motif.
     */
    @Transactional
    public void correctStudentStatus(TrainingSession session, Long studentId, AttendanceStatus status,
                                     String comment, Monitor author) {
        guard.requireCorrect(session.getGroup().getId());
        if (session.getStatus() != SessionStatus.VALIDATED) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Cette correction ne vaut que pour un appel deja valide.");
        }
        ecrirePresenceEleve(session, studentId, status, comment, author);
        alertService.evaluateGroup(session.getGroup(), session.getDate());
    }

    @Transactional
    public void cancel(TrainingSession session) {
        session.setStatus(SessionStatus.CANCELLED);
        sessionRepository.save(session);
    }

    private void requireEditable(TrainingSession session) {
        if (session.getStatus() == SessionStatus.VALIDATED) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "L'appel est valide. Un administrateur doit le rouvrir pour le modifier.");
        }
        if (session.getStatus() == SessionStatus.CANCELLED) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Cette seance est annulee.");
        }
    }

    // -------------------------------------------------------------- registre

    /** Historique d'un eleve sur ses {@code weeks} dernieres seances. */
    @Transactional(readOnly = true)
    public StudentHistory history(Student student, int weeks) {
        Map<LocalDate, AttendanceStatus> byDate = new HashMap<>();
        for (StudentAttendance record : studentAttendanceRepository.findByStudentOrderBySession_DateDesc(student)) {
            byDate.put(record.getSession().getDate(), record.getStatus());
        }
        List<StudentHistory.Entry> entries = new ArrayList<>();
        // Les dates de l'eleve, pas celles du groupe : un eleve du mardi n'a
        // rien a montrer sur une colonne de dimanche, et l'y afficher vide le
        // ferait passer pour absent.
        for (LocalDate date : datesDeLEleve(student, weeks)) {
            entries.add(new StudentHistory.Entry(date, byDate.get(date)));
        }
        return new StudentHistory(student, entries);
    }

    /** Registre du groupe : une ligne par eleve sur les memes dates. */
    @Transactional(readOnly = true)
    public List<StudentHistory> groupRegister(TrainingGroup group, int weeks) {
        List<StudentHistory> rows = new ArrayList<>();
        for (Student student : studentRepository.findByGroupAndActiveTrueOrderByLastNameAscFirstNameAsc(group)) {
            rows.add(history(student, weeks));
        }
        return rows;
    }

    @Transactional(readOnly = true)
    public List<LocalDate> registerDates(TrainingGroup group, int weeks) {
        return calendar.lastSessions(group, LocalDate.now(), weeks);
    }

    /**
     * Les dernieres dates ou cet eleve etait attendu. Un eleve ne vient pas
     * forcement tous les jours de son groupe : l'historique se lit sur ses
     * jours a lui, sans quoi les jours ou il n'etait pas attendu le feraient
     * passer pour absent.
     */
    private List<LocalDate> datesDeLEleve(Student student, int count) {
        List<LocalDate> dates = new ArrayList<>();
        for (LocalDate date : calendar.lastSessions(student.getGroup(), LocalDate.now(), count * 3)) {
            if (student.trainsOn(date.getDayOfWeek())) {
                dates.add(date);
            }
            if (dates.size() == count) {
                break;
            }
        }
        return dates;
    }
}
