package fr.clubsportif.presences.service;

import fr.clubsportif.presences.domain.AttendanceStatus;
import fr.clubsportif.presences.domain.Club;
import fr.clubsportif.presences.domain.MonitorAttendance;
import fr.clubsportif.presences.domain.MonitorPresence;
import fr.clubsportif.presences.domain.SessionStatus;
import fr.clubsportif.presences.domain.Student;
import fr.clubsportif.presences.domain.StudentAttendance;
import fr.clubsportif.presences.domain.TrainingGroup;
import fr.clubsportif.presences.domain.TrainingSession;
import fr.clubsportif.presences.repository.MonitorAttendanceRepository;
import fr.clubsportif.presences.repository.StudentAttendanceRepository;
import fr.clubsportif.presences.repository.StudentRepository;
import fr.clubsportif.presences.repository.TrainingGroupRepository;
import fr.clubsportif.presences.repository.TrainingSessionRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * Calcul des statistiques de presence.
 *
 * Deux principes guident ce service :
 *
 * 1. Seules les seances VALIDEES comptent. Un appel en cours ou annule n'a pas
 *    de sens statistique et fausserait les taux vers le bas.
 * 2. La geometrie des graphiques est calculee ici, pas dans les gabarits. Les
 *    vues se contentent de placer des coordonnees deja pretes, ce qui rend le
 *    calcul testable et evite toute logique dans le HTML.
 *
 * Le volume attendu — quelques groupes, quelques dizaines de seances — autorise
 * un parcours simple seance par seance. A plus grande echelle, il faudrait des
 * agregats calcules par la base.
 */
@Service
public class StatisticsService {

    /** Fenetre d'observation par defaut, en semaines. */
    public static final int DEFAULT_WEEKS = 12;
    public static final int MIN_WEEKS = 4;
    public static final int MAX_WEEKS = 52;

    // Geometrie du graphique de tendance, en unites de viewBox SVG.
    private static final int CHART_WIDTH = 720;
    private static final int CHART_HEIGHT = 220;
    private static final int PAD_LEFT = 34;
    private static final int PAD_RIGHT = 12;
    private static final int PAD_TOP = 14;
    private static final int PAD_BOTTOM = 30;

    private final TrainingSessionRepository sessionRepository;
    private final StudentAttendanceRepository attendanceRepository;
    private final MonitorAttendanceRepository monitorAttendanceRepository;
    private final TrainingGroupRepository groupRepository;
    private final StudentRepository studentRepository;
    private final SessionCalendar calendar;

    public StatisticsService(TrainingSessionRepository sessionRepository,
                             StudentAttendanceRepository attendanceRepository,
                             MonitorAttendanceRepository monitorAttendanceRepository,
                             TrainingGroupRepository groupRepository,
                             StudentRepository studentRepository,
                             SessionCalendar calendar) {
        this.sessionRepository = sessionRepository;
        this.attendanceRepository = attendanceRepository;
        this.monitorAttendanceRepository = monitorAttendanceRepository;
        this.groupRepository = groupRepository;
        this.studentRepository = studentRepository;
        this.calendar = calendar;
    }

    // ------------------------------------------------------------- resultats

    /** Un point de la courbe : une seance, son taux, et ses coordonnees SVG. */
    public record SessionPoint(LocalDate date, int present, int total, int rate, int x, int y) {
    }

    /** Une part de la repartition des statuts, avec sa largeur en pourcentage. */
    public record StatusSlice(AttendanceStatus status, long count, int percent) {
        public String getLabel() {
            return status.getLabel();
        }

        public String getKey() {
            return status.name().toLowerCase();
        }
    }

    /** Assiduite d'un eleve sur la periode. */
    public record StudentRate(String name, int present, int total, int rate) {
    }

    /** Ligne de comparaison entre groupes. */
    public record GroupSummary(Long groupId, String groupName, int sessions, int headcount, int rate) {
    }

    /**
     * Statistiques d'un groupe.
     *
     * @param axisLabels graduations de l'axe vertical, du haut vers le bas
     */
    public record GroupStatistics(TrainingGroup group,
                                  int weeks,
                                  int sessionCount,
                                  int headcount,
                                  long studentCount,
                                  int averageRate,
                                  int monitorAverage,
                                  List<SessionPoint> timeline,
                                  String linePoints,
                                  String areaPath,
                                  List<StatusSlice> distribution,
                                  List<StudentRate> students,
                                  List<Integer> axisLabels) {

        /** Aucun eleve inscrit : il n'y a rien a mesurer, et rien ne le corrigera sauf une inscription. */
        public boolean isWithoutStudents() {
            return studentCount == 0;
        }

        /** Des eleves, mais aucun appel valide sur la periode. */
        public boolean isWithoutSessions() {
            return studentCount > 0 && sessionCount == 0;
        }

        public boolean isEmpty() {
            return sessionCount == 0;
        }

        public int getChartWidth() {
            return CHART_WIDTH;
        }

        public int getChartHeight() {
            return CHART_HEIGHT;
        }
    }

    /** Statistiques agregees sur plusieurs groupes. */
    public record ClubStatistics(int weeks,
                                 int sessionCount,
                                 int averageRate,
                                 int headcount,
                                 List<GroupSummary> groups) {

        /** Aucun groupe actif dans le club. */
        public boolean isEmpty() {
            return groups.isEmpty();
        }

        /** Des groupes, mais pas un seul eleve inscrit. */
        public boolean isWithoutStudents() {
            return !groups.isEmpty() && headcount == 0;
        }
    }

    // --------------------------------------------------------------- calculs

    /** Borne la fenetre demandee dans les limites acceptees. */
    public int boundWeeks(int weeks) {
        return Math.min(Math.max(weeks, MIN_WEEKS), MAX_WEEKS);
    }

    @Transactional(readOnly = true)
    public GroupStatistics forGroup(TrainingGroup group, int weeks) {
        int bounded = boundWeeks(weeks);
        // Borne haute : aujourd'hui. La fenetre reste exprimee en semaines quel
        // que soit le nombre de jours d'entrainement du groupe.
        LocalDate to = LocalDate.now();
        LocalDate from = to.minusWeeks(bounded - 1L);

        List<TrainingSession> sessions = sessionRepository
                .findByGroupAndDateBetweenOrderByDateAsc(group, from, to)
                .stream()
                .filter(session -> session.getStatus() == SessionStatus.VALIDATED)
                .toList();

        List<SessionPoint> timeline = new ArrayList<>();
        Map<AttendanceStatus, Long> counts = new EnumMap<>(AttendanceStatus.class);
        Map<String, int[]> perStudent = new java.util.LinkedHashMap<>();
        int totalPresent = 0;
        int totalRecords = 0;
        int monitorPresences = 0;

        for (TrainingSession session : sessions) {
            List<StudentAttendance> records = attendanceRepository.findBySession(session);
            int present = 0;
            for (StudentAttendance record : records) {
                AttendanceStatus status = record.getStatus();
                counts.merge(status, 1L, Long::sum);

                Student student = record.getStudent();
                int[] tally = perStudent.computeIfAbsent(student.getFullName(), key -> new int[2]);
                tally[1]++;
                if (status != null && status.isCountsAsPresent()) {
                    present++;
                    tally[0]++;
                }
            }
            totalPresent += present;
            totalRecords += records.size();
            timeline.add(new SessionPoint(session.getDate(), present, records.size(),
                    percent(present, records.size()), 0, 0));

            for (MonitorAttendance record : monitorAttendanceRepository.findBySession(session)) {
                if (record.getStatus() == MonitorPresence.PRESENT) {
                    monitorPresences++;
                }
            }
        }

        List<SessionPoint> placed = place(timeline);
        int averageRate = percent(totalPresent, totalRecords);
        // L'effectif vient de la base, pas des seances : un groupe peut compter
        // des eleves sans qu'aucun appel n'ait encore ete valide.
        long studentCount = studentRepository.countByGroupAndActiveTrue(group);

        return new GroupStatistics(
                group,
                bounded,
                sessions.size(),
                (int) studentCount,
                studentCount,
                averageRate,
                sessions.isEmpty() ? 0 : Math.round((float) monitorPresences / sessions.size()),
                placed,
                linePoints(placed),
                areaPath(placed),
                distribution(counts, totalRecords),
                students(perStudent),
                List.of(100, 75, 50, 25, 0));
    }

    @Transactional(readOnly = true)
    public ClubStatistics forClub(Club club, int weeks) {
        int bounded = boundWeeks(weeks);
        List<GroupSummary> summaries = new ArrayList<>();
        int sessions = 0;
        int present = 0;
        int records = 0;
        int headcount = 0;

        for (TrainingGroup group : groupRepository.findByClubAndActiveTrueOrderByNameAsc(club)) {
            GroupStatistics stats = forGroup(group, bounded);
            summaries.add(new GroupSummary(group.getId(), group.getName(),
                    stats.sessionCount(), stats.headcount(), stats.averageRate()));
            sessions += stats.sessionCount();
            headcount += stats.headcount();
            for (SessionPoint point : stats.timeline()) {
                present += point.present();
                records += point.total();
            }
        }

        summaries.sort(Comparator.comparingInt(GroupSummary::rate).reversed());
        return new ClubStatistics(bounded, sessions, percent(present, records), headcount, summaries);
    }

    // ------------------------------------------------------------- geometrie

    /**
     * Attribue a chaque point ses coordonnees dans le repere SVG. Un point
     * unique est centre plutot que colle au bord gauche.
     */
    private List<SessionPoint> place(List<SessionPoint> points) {
        if (points.isEmpty()) {
            return List.of();
        }
        int plotWidth = CHART_WIDTH - PAD_LEFT - PAD_RIGHT;
        int plotHeight = CHART_HEIGHT - PAD_TOP - PAD_BOTTOM;
        List<SessionPoint> placed = new ArrayList<>(points.size());

        for (int i = 0; i < points.size(); i++) {
            SessionPoint point = points.get(i);
            int x = points.size() == 1
                    ? PAD_LEFT + plotWidth / 2
                    : PAD_LEFT + Math.round((float) i * plotWidth / (points.size() - 1));
            int y = PAD_TOP + Math.round(plotHeight * (100 - point.rate()) / 100f);
            placed.add(new SessionPoint(point.date(), point.present(), point.total(), point.rate(), x, y));
        }
        return placed;
    }

    private String linePoints(List<SessionPoint> points) {
        StringBuilder sb = new StringBuilder();
        for (SessionPoint point : points) {
            if (sb.length() > 0) {
                sb.append(' ');
            }
            sb.append(point.x()).append(',').append(point.y());
        }
        return sb.toString();
    }

    /** Aire sous la courbe : la ligne, puis retour par la base du graphique. */
    private String areaPath(List<SessionPoint> points) {
        if (points.isEmpty()) {
            return "";
        }
        int base = CHART_HEIGHT - PAD_BOTTOM;
        StringBuilder sb = new StringBuilder();
        sb.append('M').append(points.get(0).x()).append(' ').append(base);
        for (SessionPoint point : points) {
            sb.append(" L").append(point.x()).append(' ').append(point.y());
        }
        sb.append(" L").append(points.get(points.size() - 1).x()).append(' ').append(base).append(" Z");
        return sb.toString();
    }

    // ----------------------------------------------------------------- outils

    private List<StatusSlice> distribution(Map<AttendanceStatus, Long> counts, int total) {
        List<StatusSlice> slices = new ArrayList<>();
        for (AttendanceStatus status : AttendanceStatus.values()) {
            long count = counts.getOrDefault(status, 0L);
            if (count > 0) {
                slices.add(new StatusSlice(status, count, percent((int) count, total)));
            }
        }
        return slices;
    }

    private List<StudentRate> students(Map<String, int[]> perStudent) {
        List<StudentRate> rates = new ArrayList<>();
        perStudent.forEach((name, tally) ->
                rates.add(new StudentRate(name, tally[0], tally[1], percent(tally[0], tally[1]))));
        // Les plus fragiles en premier : c'est la lecture utile pour un moniteur.
        rates.sort(Comparator.comparingInt(StudentRate::rate).thenComparing(StudentRate::name));
        return rates;
    }

    private int percent(int part, int total) {
        return total == 0 ? 0 : Math.round(part * 100f / total);
    }
}
