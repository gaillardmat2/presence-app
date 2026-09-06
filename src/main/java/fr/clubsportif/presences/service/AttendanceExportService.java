package fr.clubsportif.presences.service;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.ResultSetExtractor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;

/**
 * Export des presences au format CSV.
 *
 * Deux choix dictes par la destination reelle du fichier, un tableur francais :
 * le separateur est le <strong>point-virgule</strong>, et le fichier commence par
 * une marque d'ordre des octets. Sans elle, Excel lit l'UTF-8 comme du latin-1 et
 * tous les accents ressortent en charabia — le genre de detail qui fait conclure
 * que « l'export ne marche pas ».
 */
@Service
public class AttendanceExportService {

    /** Marque d'ordre des octets, pour qu'Excel reconnaisse l'UTF-8. */
    private static final String BOM = "\uFEFF";

    private static final char SEP = ';';

    private final JdbcTemplate jdbc;

    public AttendanceExportService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Presences des eleves, du 1er janvier de l'annee au 31 decembre. */
    @Transactional(readOnly = true)
    public String students(int year) {
        StringBuilder csv = new StringBuilder(BOM);
        entete(csv, "Club", "Groupe", "Date", "Seance", "Nom", "Prenom",
                "Statut", "Compte comme", "Commentaire");

        jdbc.query("""
                select c.name as club, g.name as groupe, s.session_date as seance_date, s.status as seance,
                       e.last_name as nom, e.first_name as prenom,
                       a.status as statut, a.comment as commentaire
                  from student_attendance a
                  join training_session s on s.id = a.session_id
                  join training_group g on g.id = s.group_id
                  join club c on c.id = g.club_id
                  join student e on e.id = a.student_id
                 where s.session_date >= ? and s.session_date <= ?
                 order by c.name, g.name, s.session_date, e.last_name, e.first_name
                """,
                (ResultSetExtractor<Void>) rs -> {
                    while (rs.next()) {
                        ligne(csv,
                                rs.getString("club"),
                                rs.getString("groupe"),
                                rs.getString("seance_date"),
                                rs.getString("seance"),
                                rs.getString("nom"),
                                rs.getString("prenom"),
                                rs.getString("statut"),
                                compteComme(rs.getString("statut")),
                                rs.getString("commentaire"));
                    }
                    return null;
                },
                LocalDate.of(year, 1, 1), LocalDate.of(year, 12, 31));

        return csv.toString();
    }

    /** Presences des moniteurs, meme periode. */
    @Transactional(readOnly = true)
    public String monitors(int year) {
        StringBuilder csv = new StringBuilder(BOM);
        entete(csv, "Club", "Groupe", "Date", "Seance", "Nom", "Prenom",
                "Statut", "Motif", "Declare a l'avance", "Minutes prestees");

        jdbc.query("""
                select c.name as club, g.name as groupe, s.session_date as seance_date, s.status as seance,
                       m.last_name as nom, m.first_name as prenom,
                       a.status as statut, a.reason as motif, a.declared_in_advance as avance,
                       a.minutes as minutes
                  from monitor_attendance a
                  join training_session s on s.id = a.session_id
                  join training_group g on g.id = s.group_id
                  join club c on c.id = g.club_id
                  join monitor m on m.id = a.monitor_id
                 where s.session_date >= ? and s.session_date <= ?
                 order by c.name, g.name, s.session_date, m.last_name, m.first_name
                """,
                (ResultSetExtractor<Void>) rs -> {
                    while (rs.next()) {
                        ligne(csv,
                                rs.getString("club"),
                                rs.getString("groupe"),
                                rs.getString("seance_date"),
                                rs.getString("seance"),
                                rs.getString("nom"),
                                rs.getString("prenom"),
                                rs.getString("statut"),
                                rs.getString("motif"),
                                rs.getBoolean("avance") ? "oui" : "non",
                                rs.getObject("minutes") == null ? "" : rs.getString("minutes"));
                    }
                    return null;
                },
                LocalDate.of(year, 1, 1), LocalDate.of(year, 12, 31));

        return csv.toString();
    }

    /**
     * Rappelle si le statut compte comme une presence. La colonne evite au
     * lecteur du tableur de redecouvrir seul qu'un retard compte comme present,
     * et qu'une absence excusee compte comme une absence.
     */
    private String compteComme(String statut) {
        if (statut == null) {
            return "";
        }
        return switch (statut) {
            case "PRESENT", "LATE" -> "presence";
            case "ABSENT", "EXCUSED" -> "absence";
            default -> "";
        };
    }

    private void entete(StringBuilder csv, String... colonnes) {
        ligne(csv, colonnes);
    }

    private void ligne(StringBuilder csv, String... valeurs) {
        for (int i = 0; i < valeurs.length; i++) {
            if (i > 0) {
                csv.append(SEP);
            }
            csv.append(echapper(valeurs[i]));
        }
        csv.append("\r\n");
    }

    /**
     * Guillemets doubles des que la valeur contient un separateur, un guillemet
     * ou un saut de ligne — un commentaire de moniteur peut contenir les trois.
     */
    private String echapper(String valeur) {
        if (valeur == null || valeur.isEmpty()) {
            return "";
        }
        boolean besoin = valeur.indexOf(SEP) >= 0
                || valeur.indexOf('"') >= 0
                || valeur.indexOf('\n') >= 0
                || valeur.indexOf('\r') >= 0;
        if (!besoin) {
            return valeur;
        }
        return '"' + valeur.replace("\"", "\"\"") + '"';
    }
}
