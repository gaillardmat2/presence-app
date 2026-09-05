package fr.clubsportif.presences.service;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.Map;

/**
 * Empreinte de l'activite d'un groupe sur une seance.
 *
 * <p>Deux moniteurs peuvent tenir la meme feuille en meme temps, chacun sur son
 * telephone. Celui qui a ouvert la page en premier travaille alors sur un etat
 * perime sans le savoir. Le service produit une chaine qui change des que
 * quelque chose bouge ; la page la compare a la sienne toutes les vingt
 * secondes et propose de recharger.</p>
 *
 * <p>Ce n'est deliberement pas un rafraichissement automatique : depuis que la
 * saisie ne part qu'a la validation, recharger sans prevenir effacerait les
 * statuts touches et non encore valides. La page signale, l'utilisateur decide.</p>
 *
 * <h2>Ce que l'empreinte voit, et ce qu'elle ne voit pas</h2>
 * Elle voit les presences ecrites (eleves et moniteurs), le changement d'etat de
 * la seance — validation, reouverture — et l'arrivee ou le depart d'un eleve
 * dans le groupe. Elle ne voit pas la retouche des coordonnees d'un eleve
 * deja present : la table {@code student} ne porte pas de date de modification,
 * et en ajouter une pour ce seul besoin ne le vaut pas ici.
 */
@Service
public class GroupActivityService {

    private final JdbcTemplate jdbc;

    public GroupActivityService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Transactional(readOnly = true)
    public String stamp(Long groupId, LocalDate date) {
        if (groupId == null || date == null) {
            return "";
        }

        Map<String, Object> ligne = jdbc.queryForMap("""
                select
                  (select max(a.recorded_at)
                     from student_attendance a
                     join training_session s on s.id = a.session_id
                    where s.group_id = ? and s.session_date = ?)            as eleves,
                  (select max(a.recorded_at)
                     from monitor_attendance a
                     join training_session s on s.id = a.session_id
                    where s.group_id = ? and s.session_date = ?)            as moniteurs,
                  (select max(s.status)
                     from training_session s
                    where s.group_id = ? and s.session_date = ?)            as etat,
                  (select count(*) from student
                    where group_id = ? and active = true)                   as effectif,
                  (select max(id) from student where group_id = ?)          as dernier
                """,
                groupId, date, groupId, date, groupId, date, groupId, groupId);

        StringBuilder empreinte = new StringBuilder();
        for (Object valeur : ligne.values()) {
            empreinte.append(valeur == null ? "-" : valeur.toString()).append('|');
        }
        return empreinte.toString();
    }
}
