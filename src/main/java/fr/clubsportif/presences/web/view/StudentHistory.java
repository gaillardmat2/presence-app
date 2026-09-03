package fr.clubsportif.presences.web.view;

import fr.clubsportif.presences.domain.AttendanceStatus;
import fr.clubsportif.presences.domain.Student;

import java.time.LocalDate;
import java.util.List;

/** Historique de presence d'un eleve, de la seance la plus recente a la plus ancienne. */
public record StudentHistory(Student student, List<Entry> entries) {

    public record Entry(LocalDate date, AttendanceStatus status) {

        public String cssClass() {
            if (status == null) {
                return "cell-unknown";
            }
            return switch (status) {
                case PRESENT -> "cell-present";
                case LATE -> "cell-late";
                case ABSENT -> "cell-absent";
                case EXCUSED -> "cell-excused";
            };
        }
    }

    public long presentCount() {
        return entries.stream()
                .filter(entry -> entry.status() != null && entry.status().isCountsAsPresent())
                .count();
    }

    public int rate() {
        if (entries.isEmpty()) {
            return 0;
        }
        return (int) Math.round(100.0 * presentCount() / entries.size());
    }

    /** Nombre d'absences consecutives en partant de la seance la plus recente. */
    public int consecutiveAbsences() {
        int count = 0;
        for (Entry entry : entries) {
            if (entry.status() != null && entry.status().isCountsAsPresent()) {
                return count;
            }
            count++;
        }
        return count;
    }
}
