package fr.clubsportif.presences.service;

import fr.clubsportif.presences.domain.Club;
import fr.clubsportif.presences.service.XlsxWriter.Cell;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.text.Normalizer;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Le registre des presences d'un club, groupe par groupe.
 *
 * <h2>Une seule lecture pour l'ecran, le papier et le classeur</h2>
 * L'ecran d'administration, l'impression et le fichier .xlsx affichent la meme
 * chose parce qu'ils lisent la meme methode. Trois lectures separees auraient
 * fini par donner trois registres differents du meme mois, et c'est le genre
 * d'ecart qu'on ne decouvre qu'en assemblee generale.
 *
 * <h2>Les colonnes sont les seances tenues</h2>
 * Une colonne par seance <strong>enregistree</strong> dans la periode, et non
 * par dimanche du calendrier : une seance annulee n'a pas a faire une colonne
 * de croix, et un groupe du mardi n'a pas les memes dates que celui du
 * dimanche. Les groupes sont donc traites separement de bout en bout.
 *
 * <h2>Ce qu'une case veut dire</h2>
 * <code>P</code> present, <code>R</code> retard, <code>E</code> absence
 * excusee, <code>A</code> absent, et une case vide quand rien n'a ete saisi —
 * ce qui n'est pas la meme chose qu'une absence, et ne doit donc pas s'ecrire
 * comme elle. Le taux compte les presences et les retards sur les seances
 * saisies, comme partout ailleurs dans l'application.
 */
@Service
public class RegisterExportService {

    /** Le registre d'un groupe : ses dates, ses eleves, ses moniteurs. */
    public record Bloc(Long groupeId, String groupe, List<LocalDate> dates,
                       List<Ligne> eleves, List<Ligne> moniteurs) {

        public Long getGroupeId() {
            return groupeId;
        }

        public String getGroupe() {
            return groupe;
        }

        public List<LocalDate> getDates() {
            return dates;
        }

        public List<Ligne> getEleves() {
            return eleves;
        }

        public List<Ligne> getMoniteurs() {
            return moniteurs;
        }

        public int getNombreSeances() {
            return dates.size();
        }

        public boolean isVide() {
            return dates.isEmpty() || (eleves.isEmpty() && moniteurs.isEmpty());
        }
    }

    /**
     * Une ligne du registre : un eleve ou un moniteur, ses cases dans l'ordre
     * des dates du groupe.
     *
     * @param minutes minutes prestees, pour un moniteur ; null pour un eleve
     */
    public record Ligne(String nom, List<String> cases, int presences, int saisies, Integer minutes) {

        public String getNom() {
            return nom;
        }

        public List<String> getCases() {
            return cases;
        }

        public int getPresences() {
            return presences;
        }

        public int getSaisies() {
            return saisies;
        }

        public Integer getMinutes() {
            return minutes;
        }

        /** Sur les seances saisies : une seance sans saisie ne compte ni pour ni contre. */
        public int getTaux() {
            return saisies == 0 ? 0 : Math.round(presences * 100f / saisies);
        }

        public String getTauxLabel() {
            return saisies == 0 ? "—" : getTaux() + " %";
        }

        /** « 12 h 30 », comme sur la feuille d'appel. */
        public String getDureeLabel() {
            if (minutes == null || minutes == 0) {
                return "";
            }
            return minutes / 60 + " h " + String.format("%02d", minutes % 60);
        }
    }

    private final JdbcTemplate jdbc;

    public RegisterExportService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    // ------------------------------------------------------------- lecture

    /**
     * Le registre du club sur une periode, un bloc par groupe.
     *
     * @param groupId un seul groupe, ou null pour tous ceux du club
     */
    @Transactional(readOnly = true)
    public List<Bloc> registre(Long clubId, Long groupId, LocalDate du, LocalDate au) {
        List<Bloc> blocs = new ArrayList<>();

        // Le groupe passe en parametre, jamais concatene : une requete se lit
        // mieux d'un tenant, et un identifiant colle dans du SQL est une
        // habitude qui finit par coller autre chose.
        List<Map<String, Object>> groupes = groupId == null
                ? jdbc.queryForList("""
                        select g.id as id, g.name as nom
                          from training_group g
                         where g.club_id = ?
                         order by g.name asc
                        """, clubId)
                : jdbc.queryForList("""
                        select g.id as id, g.name as nom
                          from training_group g
                         where g.club_id = ? and g.id = ?
                        """, clubId, groupId);

        for (Map<String, Object> groupe : groupes) {
            Long id = ((Number) groupe.get("id")).longValue();
            List<LocalDate> dates = dates(id, du, au);
            blocs.add(new Bloc(id, (String) groupe.get("nom"), dates,
                    eleves(id, dates, du, au), moniteurs(id, dates, du, au)));
        }
        return blocs;
    }

    private List<LocalDate> dates(Long groupId, LocalDate du, LocalDate au) {
        return jdbc.queryForList("""
                select session_date from training_session
                 where group_id = ? and session_date between ? and ?
                 order by session_date asc
                """, LocalDate.class, groupId, du, au);
    }

    private List<Ligne> eleves(Long groupId, List<LocalDate> dates, LocalDate du, LocalDate au) {
        // Les eleves actifs, plus ceux qui ont une presence dans la periode :
        // un eleve parti en janvier a bien suivi les seances de septembre, et
        // un registre qui les efface ne temoigne plus de rien.
        List<Map<String, Object>> lignes = jdbc.queryForList("""
                select e.id as id,
                       coalesce(p.last_name, e.last_name) as nom,
                       coalesce(p.first_name, e.first_name) as prenom
                  from student e
                  left join person p on p.id = e.person_id
                 where e.group_id = ?
                   and (e.active = true
                        or exists (select 1 from student_attendance a
                                     join training_session s on s.id = a.session_id
                                    where a.student_id = e.id
                                      and s.session_date between ? and ?))
                 order by nom asc, prenom asc
                """, groupId, du, au);

        Map<Long, Map<LocalDate, String>> statuts = new LinkedHashMap<>();
        jdbc.queryForList("""
                select a.student_id as id, s.session_date as jour, a.status as statut
                  from student_attendance a
                  join training_session s on s.id = a.session_id
                 where s.group_id = ? and s.session_date between ? and ?
                """, groupId, du, au).forEach(ligne -> statuts
                .computeIfAbsent(((Number) ligne.get("id")).longValue(), cle -> new LinkedHashMap<>())
                .put(jour(ligne.get("jour")), (String) ligne.get("statut")));

        List<Ligne> resultat = new ArrayList<>();
        for (Map<String, Object> ligne : lignes) {
            Long id = ((Number) ligne.get("id")).longValue();
            resultat.add(construire(ligne.get("nom") + " " + ligne.get("prenom"),
                    dates, statuts.getOrDefault(id, Map.of()), null));
        }
        return resultat;
    }

    private List<Ligne> moniteurs(Long groupId, List<LocalDate> dates, LocalDate du, LocalDate au) {
        List<Map<String, Object>> presences = jdbc.queryForList("""
                select m.id as id,
                       coalesce(p.last_name, m.last_name) as nom,
                       coalesce(p.first_name, m.first_name) as prenom,
                       s.session_date as jour, a.status as statut, a.minutes as minutes
                  from monitor_attendance a
                  join training_session s on s.id = a.session_id
                  join monitor m on m.id = a.monitor_id
                  left join person p on p.id = m.person_id
                 where s.group_id = ? and s.session_date between ? and ?
                 order by nom asc, prenom asc
                """, groupId, du, au);

        Map<Long, String> noms = new LinkedHashMap<>();
        Map<Long, Map<LocalDate, String>> statuts = new LinkedHashMap<>();
        Map<Long, Integer> minutes = new LinkedHashMap<>();
        for (Map<String, Object> ligne : presences) {
            Long id = ((Number) ligne.get("id")).longValue();
            noms.putIfAbsent(id, ligne.get("nom") + " " + ligne.get("prenom"));
            statuts.computeIfAbsent(id, cle -> new LinkedHashMap<>())
                    .put(jour(ligne.get("jour")), (String) ligne.get("statut"));
            Number duree = (Number) ligne.get("minutes");
            if (duree != null) {
                minutes.merge(id, duree.intValue(), Integer::sum);
            }
        }

        List<Ligne> resultat = new ArrayList<>();
        for (Map.Entry<Long, String> moniteur : noms.entrySet()) {
            resultat.add(construire(moniteur.getValue(), dates,
                    statuts.getOrDefault(moniteur.getKey(), Map.of()),
                    minutes.getOrDefault(moniteur.getKey(), 0)));
        }
        return resultat;
    }

    private Ligne construire(String nom, List<LocalDate> dates,
                             Map<LocalDate, String> statuts, Integer minutes) {
        List<String> cases = new ArrayList<>();
        int presences = 0;
        int saisies = 0;
        for (LocalDate date : dates) {
            String marque = marque(statuts.get(date));
            cases.add(marque);
            if (!marque.isEmpty()) {
                saisies++;
                if ("P".equals(marque) || "R".equals(marque)) {
                    presences++;
                }
            }
        }
        return new Ligne(nom, cases, presences, saisies, minutes);
    }

    /**
     * La marque d'une case. « Non renseigne » cote moniteur vaut case vide :
     * c'est litteralement ce que dit ce statut, et l'ecrire « A » ferait porter
     * une absence a quelqu'un dont personne n'a rien dit.
     */
    private static String marque(String statut) {
        if (statut == null) {
            return "";
        }
        return switch (statut) {
            case "PRESENT" -> "P";
            case "LATE" -> "R";
            case "EXCUSED" -> "E";
            case "ABSENT" -> "A";
            default -> "";
        };
    }

    private static LocalDate jour(Object valeur) {
        if (valeur instanceof java.sql.Date date) {
            return date.toLocalDate();
        }
        return (LocalDate) valeur;
    }

    // ------------------------------------------------------------ classeur

    public byte[] classeur(Club club, List<Bloc> blocs, LocalDate du, LocalDate au) {
        XlsxWriter classeur = new XlsxWriter();

        XlsxWriter.Feuille resume = classeur.feuille("Récapitulatif").sansEnteteEnPremiereLigne()
                .impression(XlsxWriter.Impression.a4Portrait());
        resume.largeurs(34, 12, 12, 12);
        resume.ligne(Cell.gras(club.getName() + " — registre des présences"));
        resume.ligne(Cell.texte("Du " + jourCourt(du) + " au " + jourCourt(au)));
        resume.ligneVide();
        resume.entete("Groupe", "Séances", "Élèves", "Moniteurs");

        // Le recapitulatif compte ce que portent les onglets des groupes : il
        // ne peut donc s'ecrire qu'une fois ceux-ci construits, et l'on sait
        // ou chacun range ses dates et ses lignes.
        List<Cell[]> lignesDuResume = new ArrayList<>();
        for (Bloc bloc : blocs) {
            // Une colonne par seance : la feuille est large par nature. Couchee,
            // tout dans la largeur, et autant de pages en hauteur qu'il faut —
            // une page unique reduirait trois cents eleves a l'illisible.
            XlsxWriter.Feuille feuille = classeur.feuille(bloc.getGroupe())
                    .sansEnteteEnPremiereLigne()
                    .impression(XlsxWriter.Impression.a4Paysage());
            int[] largeurs = new int[bloc.getDates().size() + 3];
            largeurs[0] = 26;
            for (int i = 1; i < largeurs.length; i++) {
                largeurs[i] = 8;
            }
            feuille.largeurs(largeurs);

            feuille.ligne(Cell.gras(club.getName() + " — " + bloc.getGroupe()));
            feuille.ligne(Cell.texte("Du " + jourCourt(du) + " au " + jourCourt(au)
                    + " · " + bloc.getNombreSeances() + " séance(s)"));
            feuille.ligneVide();

            if (bloc.getDates().isEmpty()) {
                feuille.ligne(Cell.texte("Aucune séance enregistrée sur cette période."));
                lignesDuResume.add(new Cell[]{Cell.texte(bloc.getGroupe()),
                        Cell.nombre(0), Cell.nombre(0), Cell.nombre(0)});
                continue;
            }

            Plage eleves = section(feuille, "Élèves", bloc, bloc.getEleves(), false);
            feuille.ligneVide();
            Plage moniteurs = section(feuille, "Moniteurs", bloc, bloc.getMoniteurs(), true);

            String derniereDate = XlsxWriter.lettre(bloc.getDates().size());
            lignesDuResume.add(new Cell[]{
                    Cell.texte(bloc.getGroupe()),
                    Cell.formule("COUNTA(" + XlsxWriter.ref(feuille,
                                    "$B$" + eleves.entete() + ":$" + derniereDate + "$" + eleves.entete()) + ")",
                            bloc.getNombreSeances(), XlsxWriter.Style.NORMAL),
                    compte(feuille, eleves, bloc.getEleves().size()),
                    compte(feuille, moniteurs, bloc.getMoniteurs().size())});
        }
        for (Cell[] ligne : lignesDuResume) {
            resume.ligne(ligne);
        }
        resume.ligneVide();
        resume.ligne(Cell.texte("P présent · R retard · E absence excusée · A absent · vide : rien de saisi"));
        return classeur.enOctets();
    }

    /**
     * Ou une section range ses lignes : la ligne d'en-tete (celle des dates),
     * puis la premiere et la derniere ligne de personnes — {@code premiere}
     * vaut 0 quand la section n'en a aucune.
     */
    private record Plage(int entete, int premiere, int derniere) { }

    /** Le nombre de personnes d'une section, compte sur l'onglet du groupe. */
    private static Cell compte(XlsxWriter.Feuille feuille, Plage plage, int enCache) {
        if (plage.premiere() == 0) {
            return Cell.nombre(0);
        }
        return Cell.formule("COUNTA(" + XlsxWriter.ref(feuille,
                        "$A$" + plage.premiere() + ":$A$" + plage.derniere()) + ")",
                enCache, XlsxWriter.Style.NORMAL);
    }

    private Plage section(XlsxWriter.Feuille feuille, String titre, Bloc bloc,
                          List<Ligne> lignes, boolean avecDuree) {
        feuille.ligne(Cell.gras(titre));

        List<Cell> entete = new ArrayList<>();
        entete.add(Cell.entete(titre.equals("Moniteurs") ? "Moniteur" : "Élève"));
        for (LocalDate date : bloc.getDates()) {
            entete.add(Cell.entete(jourCourt(date)));
        }
        entete.add(Cell.entete("Taux"));
        if (avecDuree) {
            entete.add(Cell.entete("Temps presté"));
        }
        feuille.ligne(entete.toArray(new Cell[0]));
        int ligneEntete = feuille.nombreDeLignes();

        if (lignes.isEmpty()) {
            feuille.ligne(Cell.texte(titre.equals("Moniteurs")
                    ? "Aucune présence de moniteur sur cette période"
                    : "Aucun élève"));
            return new Plage(ligneEntete, 0, 0);
        }
        String derniereDate = XlsxWriter.lettre(bloc.getDates().size());
        for (Ligne ligne : lignes) {
            int r = feuille.nombreDeLignes() + 1;
            List<Cell> cellules = new ArrayList<>();
            cellules.add(Cell.texte(ligne.getNom()));
            for (String marque : ligne.getCases()) {
                cellules.add(Cell.texte(marque));
            }
            // Le taux se calcule sur la ligne : presences et retards, sur les
            // cases remplies. Corriger une marque dans le classeur le corrige.
            String cases = "B" + r + ":" + derniereDate + r;
            String formule = "IF(COUNTA(" + cases + ")=0,\"—\","
                    + "(COUNTIF(" + cases + ",\"P\")+COUNTIF(" + cases + ",\"R\"))/COUNTA(" + cases + "))";
            cellules.add(ligne.getSaisies() == 0
                    ? Cell.formuleTexte(formule, "—", XlsxWriter.Style.POURCENT)
                    : Cell.formule(formule, ligne.getPresences() / (double) ligne.getSaisies(),
                            XlsxWriter.Style.POURCENT));
            if (avecDuree) {
                cellules.add(Cell.texte(ligne.getDureeLabel()));
            }
            feuille.ligne(cellules);
        }
        return new Plage(ligneEntete, ligneEntete + 1, feuille.nombreDeLignes());
    }

    public String nomDeFichier(String quoi, LocalDate du, LocalDate au) {
        String base = Normalizer.normalize(quoi == null ? "club" : quoi, Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "")
                .replaceAll("[^A-Za-z0-9]+", "-")
                .replaceAll("(^-|-$)", "")
                .toLowerCase();
        if (base.isBlank()) {
            base = "club";
        }
        return "registre-" + base + "-" + du + "-" + au + ".xlsx";
    }

    private static String jourCourt(LocalDate date) {
        return String.format("%02d/%02d/%d", date.getDayOfMonth(), date.getMonthValue(), date.getYear());
    }
}
