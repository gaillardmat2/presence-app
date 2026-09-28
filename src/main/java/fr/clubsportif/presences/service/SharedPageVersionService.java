package fr.clubsportif.presences.service;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Map;

/**
 * Empreintes legeres pour les ecrans partages entre plusieurs utilisateurs.
 *
 * <p>Meme idee que {@link GroupActivityService} pour la feuille d'appel : la
 * page compare son empreinte a celle du serveur, et se recharge quand quelque
 * chose a change. Ici, le rechargement est automatique faute de saisie locale
 * non enregistree (listes, fiches, resultats de sondage).</p>
 */
@Service
public class SharedPageVersionService {

    private final JdbcTemplate jdbc;

    public SharedPageVersionService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Transactional(readOnly = true)
    public String elevesDuGroupe(Long groupId) {
        if (groupId == null) {
            return "";
        }
        Map<String, Object> ligne = jdbc.queryForMap("""
                select
                  (select count(*) from student where group_id = ? and active = true) as actifs,
                  (select count(*) from student where group_id = ? and active = false) as retires,
                  (select max(id) from student where group_id = ?) as dernier,
                  (select max(photo_updated_at) from student where group_id = ?) as photo
                """, groupId, groupId, groupId, groupId);
        return empreinte(ligne);
    }

    @Transactional(readOnly = true)
    public String ficheEleve(Long studentId) {
        if (studentId == null) {
            return "";
        }
        Map<String, Object> ligne = jdbc.queryForMap("""
                select
                  s.id, s.active, s.group_id, s.first_name, s.last_name,
                  s.photo_updated_at, p.belt, p.belt_category,
                  (select count(*) from belt_change b where b.person_id = s.person_id) as grades,
                  (select max(b.changed_at) from belt_change b where b.person_id = s.person_id) as dernier_grade
                from student s
                left join person p on p.id = s.person_id
                where s.id = ?
                """, studentId);
        return empreinte(ligne);
    }

    @Transactional(readOnly = true)
    public String sondage(Long surveyId) {
        if (surveyId == null) {
            return "";
        }
        Map<String, Object> ligne = jdbc.queryForMap("""
                select
                  s.status,
                  (select count(*) from survey_question where survey_id = s.id) as questions,
                  (select count(*) from survey_response where survey_id = s.id) as reponses,
                  (select max(submitted_at) from survey_response where survey_id = s.id) as derniere
                from survey s where s.id = ?
                """, surveyId);
        return empreinte(ligne);
    }

    private static String empreinte(Map<String, Object> ligne) {
        StringBuilder texte = new StringBuilder();
        for (Object valeur : ligne.values()) {
            texte.append(valeur == null ? "-" : valeur.toString()).append('|');
        }
        return texte.toString();
    }
}
