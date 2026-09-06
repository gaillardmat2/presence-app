package fr.clubsportif.presences.web.view;

import fr.clubsportif.presences.domain.*;

import java.time.LocalDate;
import java.util.List;

/** Feuille d'appel d'un groupe pour une date : eleves et moniteurs. */
public record AttendanceSheet(
        TrainingSession session,
        TrainingGroup group,
        LocalDate date,
        List<StudentRow> students,
        List<MonitorRow> monitors,
        /** La saisie est ouverte : appel ni valide ni annule. */
        boolean editable,
        /** Appel valide, mais un administrateur systeme peut corriger une ligne. */
        boolean correctable,
        /** L'utilisateur peut rendre la saisie aux moniteurs du groupe. */
        boolean reopenable,
        /** L'utilisateur peut encoder le temps preste par un moniteur. */
        boolean durationEditable
) {

    /** Les boutons de statut s'affichent dans les deux cas, l'action differe. */
    public boolean isActionable() {
        return editable || correctable;
    }

    public record StudentRow(Student student, AttendanceStatus status, String comment) {

        public boolean isPresent() {
            return status == AttendanceStatus.PRESENT;
        }

        public boolean isLate() {
            return status == AttendanceStatus.LATE;
        }

        public boolean isAbsent() {
            return status == AttendanceStatus.ABSENT;
        }

        public boolean isExcused() {
            return status == AttendanceStatus.EXCUSED;
        }
    }

    public record MonitorRow(Monitor monitor, MonitorPresence status, String reason,
                             boolean responsible, boolean declaredInAdvance,
                             Integer minutes, String durationLabel) {

        /** Part en heures pleines du temps encode, pour le champ « h ». */
        public Integer getHours() {
            return minutes == null ? null : minutes / 60;
        }

        /** Reste en minutes, pour le champ « min ». */
        public Integer getRemainingMinutes() {
            return minutes == null ? null : minutes % 60;
        }

        public boolean isPresent() {
            return status == MonitorPresence.PRESENT;
        }

        public boolean isAbsent() {
            return status == MonitorPresence.ABSENT;
        }

        public boolean isUnknown() {
            return status == null || status == MonitorPresence.UNKNOWN;
        }
    }

    public long presentCount() {
        return students.stream().filter(row -> row.status() == AttendanceStatus.PRESENT).count();
    }

    public long lateCount() {
        return students.stream().filter(row -> row.status() == AttendanceStatus.LATE).count();
    }

    public long absentCount() {
        return students.stream()
                .filter(row -> row.status() == AttendanceStatus.ABSENT || row.status() == AttendanceStatus.EXCUSED)
                .count();
    }

    public int studentCount() {
        return students.size();
    }

    public long monitorsPresentCount() {
        return monitors.stream().filter(MonitorRow::isPresent).count();
    }

    public long monitorsAbsentCount() {
        return monitors.stream().filter(MonitorRow::isAbsent).count();
    }

    public boolean isValidated() {
        return session != null && session.getStatus() == SessionStatus.VALIDATED;
    }
}
