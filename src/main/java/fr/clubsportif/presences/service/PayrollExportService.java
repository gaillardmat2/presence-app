package fr.clubsportif.presences.service;

import fr.clubsportif.presences.domain.Club;
import fr.clubsportif.presences.service.XlsxWriter.Cell;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.TextStyle;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Extraction des prestations des moniteurs, au format .xlsx.
 *
 * <h2>A quoi sert ce fichier</h2>
 * A calculer une paie. C'est ce qui dicte sa forme : le recapitulatif vient en
 * premier — une ligne par moniteur, le total d'heures a droite — et le detail
 * suit, pour justifier une ligne contestee. L'inverse obligerait le tresorier a
 * faire defiler trois cents lignes avant de trouver son chiffre.
 *
 * <h2>Deux nombres pour la meme duree</h2>
 * Chaque total parait deux fois : « 12 h 30 » pour la lecture, et 12,50 en
 * nombre pour la multiplication par un taux horaire. Ecrire seulement « 12 h 30 »
 * obligerait a le ressaisir ; ecrire seulement 12,5 ferait douter a chaque
 * relecture qu'il s'agisse bien de douze heures et demie.
 *
 * <h2>Ce qui est compte</h2>
 * Le temps encode, quel que soit le statut. Une presence sans temps encode
 * n'ajoute rien au total mais figure au detail avec une duree vide : c'est ainsi
 * qu'on voit ce qui reste a encoder, alors qu'un zero laisserait croire a une
 * seance faite pour rien.
 */
@Service
public class PayrollExportService {

    private final JdbcTemplate jdbc;

    public PayrollExportService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Une ligne de presence, telle qu'elle sort de la base. */
    private record Ligne(String club, String groupe, LocalDate date, String nom, String prenom,
                         String statut, Integer minutes, String encodePar, String motif) {

        String moniteur() {
            return nom + " " + prenom;
        }
    }

    /**
     * Cle de regroupement : le club et la personne. Une liste plutot qu'une
     * chaine concatenee — un nom contenant le separateur choisi fusionnerait
     * deux moniteurs dans la meme ligne de paie, et cela ne se verrait pas.
     */
    private static List<String> cle(Ligne ligne) {
        return List.of(ligne.club(), ligne.moniteur());
    }

    // ------------------------------------------------------------- entree

    /**
     * Comment le temps est ventile en colonnes. Un mois se lit seance par
     * seance — c'est ainsi qu'on verifie une paie contre un calendrier ; une
     * annee se lit mois par mois, trois cent soixante-cinq colonnes n'etant pas
     * un tableau mais un mur.
     */
    private enum Ventilation { JOUR, MOIS }

    /** Un mois, du premier au dernier jour. */
    @Transactional(readOnly = true)
    public byte[] mois(List<Club> clubs, YearMonth mois) {
        return classeur(clubs, mois.atDay(1), mois.atEndOfMonth(),
                "Prestations de " + libelle(mois), Ventilation.JOUR);
    }

    /** Une annee civile, du 1er janvier au 31 decembre. */
    @Transactional(readOnly = true)
    public byte[] annee(List<Club> clubs, int annee) {
        return classeur(clubs, LocalDate.of(annee, 1, 1), LocalDate.of(annee, 12, 31),
                "Prestations " + annee, Ventilation.MOIS);
    }

    public String nomDeFichier(YearMonth mois) {
        return "prestations-" + mois + ".xlsx";
    }

    public String nomDeFichier(int annee) {
        return "prestations-" + annee + ".xlsx";
    }

    // ------------------------------------------------------------ classeur

    private byte[] classeur(List<Club> clubs, LocalDate debut, LocalDate fin,
                            String titre, Ventilation ventilation) {

        List<Ligne> lignes = lire(clubs, debut, fin);
        XlsxWriter classeur = new XlsxWriter();

        recapitulatif(classeur, lignes, titre, debut, fin);
        if (ventilation == Ventilation.MOIS) {
            parMois(classeur, lignes, debut.getYear());
        } else {
            parJour(classeur, lignes);
        }
        detail(classeur, lignes);

        return classeur.enOctets();
    }

    /**
     * Une colonne par seance du mois, une ligne par moniteur.
     *
     * <p>C'est la feuille qu'on pose a cote d'un calendrier : « Matthys, le
     * 22/10 deux heures trente, le 29/10 deux heures trente ». Les durees y sont
     * ecrites <strong>en clair</strong> et non en nombre, parce qu'on les lit une
     * a une plutot qu'on ne les additionne — le total de la ligne, lui, est un
     * nombre, et c'est lui qu'on multiplie par un taux.</p>
     *
     * <p>Seules les dates ou quelque chose a ete saisi font une colonne. Etaler
     * les trente et un jours du mois donnerait un tableau au quart plein pour un
     * club qui s'entraine le dimanche.</p>
     */
    private void parJour(XlsxWriter classeur, List<Ligne> lignes) {
        List<LocalDate> dates = lignes.stream()
                .map(Ligne::date)
                .distinct()
                .sorted()
                .toList();

        int[] largeurs = new int[dates.size() + 4];
        largeurs[0] = 24;
        largeurs[1] = 24;
        for (int i = 0; i < dates.size(); i++) {
            largeurs[i + 2] = 11;
        }
        largeurs[largeurs.length - 2] = 14;
        largeurs[largeurs.length - 1] = 12;

        XlsxWriter.Feuille feuille = classeur.feuille("Par jour").largeurs(largeurs);

        List<String> colonnes = new ArrayList<>(List.of("Club", "Moniteur"));
        for (LocalDate date : dates) {
            colonnes.add(jourCourt(date));
        }
        colonnes.add("Temps presté");
        colonnes.add("En heures");
        feuille.entete(colonnes.toArray(new String[0]));

        Map<List<String>, Map<LocalDate, Integer>> parMoniteur = new LinkedHashMap<>();
        Map<List<String>, Ligne> reperes = new LinkedHashMap<>();
        for (Ligne ligne : lignes) {
            List<String> cle = cle(ligne);
            reperes.putIfAbsent(cle, ligne);
            Map<LocalDate, Integer> jours = parMoniteur.computeIfAbsent(cle, c -> new LinkedHashMap<>());
            if (ligne.minutes() != null) {
                jours.merge(ligne.date(), ligne.minutes(), Integer::sum);
            }
        }

        for (Map.Entry<List<String>, Map<LocalDate, Integer>> entree : parMoniteur.entrySet()) {
            Ligne repere = reperes.get(entree.getKey());
            List<Cell> cellules = new ArrayList<>();
            cellules.add(Cell.texte(repere.club()));
            cellules.add(Cell.texte(repere.moniteur()));
            int total = 0;
            for (LocalDate date : dates) {
                Integer minutes = entree.getValue().get(date);
                total += minutes == null ? 0 : minutes;
                cellules.add(minutes == null ? Cell.vide() : Cell.texte(duree(minutes)));
            }
            cellules.add(Cell.texte(duree(total)));
            cellules.add(Cell.decimal(enHeures(total)));
            feuille.ligne(cellules.toArray(new Cell[0]));
        }

        if (parMoniteur.isEmpty()) {
            feuille.ligne(Cell.texte("Aucune présence de moniteur sur cette période."));
            return;
        }

        // Total par seance : ce que le club a payé ce jour-là, tous moniteurs
        // confondus. C'est la lecture verticale, et elle vaut la ligne.
        List<Cell> totaux = new ArrayList<>();
        totaux.add(Cell.gras("Total"));
        totaux.add(Cell.vide());
        int general = 0;
        for (LocalDate date : dates) {
            int somme = 0;
            for (Map<LocalDate, Integer> jours : parMoniteur.values()) {
                Integer minutes = jours.get(date);
                somme += minutes == null ? 0 : minutes;
            }
            general += somme;
            totaux.add(somme == 0 ? Cell.vide() : Cell.gras(duree(somme)));
        }
        totaux.add(Cell.gras(duree(general)));
        totaux.add(Cell.decimal(enHeures(general)));
        feuille.ligne(totaux.toArray(new Cell[0]));
    }

    /** « dim. 22/10 » : le jour de la semaine évite de compter sur ses doigts. */
    private static String jourCourt(LocalDate date) {
        String jour = date.getDayOfWeek().getDisplayName(TextStyle.SHORT, Locale.FRENCH);
        return jour + " " + String.format("%02d/%02d", date.getDayOfMonth(), date.getMonthValue());
    }

    /**
     * Le recapitulatif. Une ligne par moniteur et par club : la meme personne
     * peut encadrer dans deux clubs, et deux paies distinctes en decoulent.
     */
    private void recapitulatif(XlsxWriter classeur, List<Ligne> lignes, String titre,
                               LocalDate debut, LocalDate fin) {

        XlsxWriter.Feuille feuille = classeur.feuille("Récapitulatif")
                .sansEnteteEnPremiereLigne()
                .largeurs(26, 22, 18, 14, 14, 14, 12);

        feuille.ligne(Cell.gras(titre));
        feuille.ligne(Cell.texte("Du " + jour(debut) + " au " + jour(fin)));
        feuille.ligneVide();

        // L'en-tete n'est plus en premiere ligne : le volet fige et le filtre
        // portent sur la ligne 1, ils ne servent donc a rien ici. C'est assume,
        // cette feuille se lit d'un coup d'oeil.
        feuille.entete("Club", "Nom", "Prénom", "Séances", "Présent",
                "Temps presté", "En heures");

        Map<List<String>, List<Ligne>> parMoniteur = new LinkedHashMap<>();
        for (Ligne ligne : lignes) {
            parMoniteur.computeIfAbsent(cle(ligne), c -> new ArrayList<>()).add(ligne);
        }

        int totalGeneral = 0;
        for (List<Ligne> groupe : parMoniteur.values()) {
            Ligne premiere = groupe.get(0);
            int minutes = 0;
            int presences = 0;
            for (Ligne ligne : groupe) {
                minutes += ligne.minutes() == null ? 0 : ligne.minutes();
                if ("PRESENT".equals(ligne.statut())) {
                    presences++;
                }
            }
            totalGeneral += minutes;
            feuille.ligne(
                    Cell.texte(premiere.club()),
                    Cell.texte(premiere.nom()),
                    Cell.texte(premiere.prenom()),
                    Cell.nombre(groupe.size()),
                    Cell.nombre(presences),
                    Cell.texte(duree(minutes)),
                    Cell.decimal(enHeures(minutes)));
        }

        if (parMoniteur.isEmpty()) {
            feuille.ligne(Cell.texte("Aucune présence de moniteur sur cette période."));
            return;
        }

        feuille.ligneVide();
        feuille.ligne(Cell.gras("Total"), Cell.vide(), Cell.vide(), Cell.vide(), Cell.vide(),
                Cell.gras(duree(totalGeneral)), Cell.decimal(enHeures(totalGeneral)));
    }

    /**
     * Douze colonnes de mois, sur l'export annuel seulement. C'est la feuille
     * qu'on ouvre quand on veut savoir ou est passe le budget, et elle n'a pas
     * de sens sur un export d'un seul mois.
     */
    private void parMois(XlsxWriter classeur, List<Ligne> lignes, int annee) {
        XlsxWriter.Feuille feuille = classeur.feuille("Par mois")
                .largeurs(26, 26, 9, 9, 9, 9, 9, 9, 9, 9, 9, 9, 9, 9, 12);

        List<String> colonnes = new ArrayList<>(List.of("Club", "Moniteur"));
        for (int m = 1; m <= 12; m++) {
            colonnes.add(mois(m));
        }
        colonnes.add("Total");
        feuille.entete(colonnes.toArray(new String[0]));

        Map<List<String>, int[]> parMoniteur = new LinkedHashMap<>();
        Map<List<String>, Ligne> reperes = new LinkedHashMap<>();
        for (Ligne ligne : lignes) {
            List<String> cle = cle(ligne);
            reperes.putIfAbsent(cle, ligne);
            int[] minutes = parMoniteur.computeIfAbsent(cle, c -> new int[12]);
            if (ligne.minutes() != null && ligne.date().getYear() == annee) {
                minutes[ligne.date().getMonthValue() - 1] += ligne.minutes();
            }
        }

        for (Map.Entry<List<String>, int[]> entree : parMoniteur.entrySet()) {
            Ligne repere = reperes.get(entree.getKey());
            List<Cell> cellules = new ArrayList<>();
            cellules.add(Cell.texte(repere.club()));
            cellules.add(Cell.texte(repere.moniteur()));
            int total = 0;
            for (int minutes : entree.getValue()) {
                total += minutes;
                cellules.add(minutes == 0 ? Cell.vide() : Cell.decimal(enHeures(minutes)));
            }
            cellules.add(Cell.decimal(enHeures(total)));
            feuille.ligne(cellules.toArray(new Cell[0]));
        }

        if (parMoniteur.isEmpty()) {
            feuille.ligne(Cell.texte("Aucune présence de moniteur sur cette année."));
        }
    }

    /** Le detail, ligne a ligne : c'est lui qui justifie un total conteste. */
    private void detail(XlsxWriter classeur, List<Ligne> lignes) {
        XlsxWriter.Feuille feuille = classeur.feuille("Détail")
                .largeurs(24, 18, 12, 11, 18, 16, 13, 13, 11, 22, 30);

        feuille.entete("Club", "Groupe", "Date", "Jour", "Nom", "Prénom",
                "Statut", "Temps presté", "En heures", "Encodé par", "Motif");

        for (Ligne ligne : lignes) {
            Integer minutes = ligne.minutes();
            feuille.ligne(
                    Cell.texte(ligne.club()),
                    Cell.texte(ligne.groupe()),
                    Cell.date(ligne.date()),
                    Cell.texte(jourDeSemaine(ligne.date())),
                    Cell.texte(ligne.nom()),
                    Cell.texte(ligne.prenom()),
                    Cell.texte(statut(ligne.statut())),
                    Cell.texte(minutes == null ? "" : duree(minutes)),
                    minutes == null ? Cell.vide() : Cell.decimal(enHeures(minutes)),
                    Cell.texte(ligne.encodePar()),
                    Cell.texte(ligne.motif()));
        }

        if (lignes.isEmpty()) {
            feuille.ligne(Cell.texte("Aucune présence de moniteur sur cette période."));
        }
    }

    // --------------------------------------------------------------- lecture

    private List<Ligne> lire(List<Club> clubs, LocalDate debut, LocalDate fin) {
        if (clubs == null || clubs.isEmpty()) {
            return List.of();
        }

        // Les identifiants viennent d'une liste deja filtree par les droits ; la
        // requete reste parametree pour que ce soit vrai meme si un jour ils
        // venaient d'ailleurs.
        String places = String.join(",", java.util.Collections.nCopies(clubs.size(), "?"));
        List<Object> parametres = new ArrayList<>();
        parametres.add(debut);
        parametres.add(fin);
        for (Club club : clubs) {
            parametres.add(club.getId());
        }

        return jdbc.query("""
                select c.name as club, g.name as groupe, s.session_date as jour,
                       m.last_name as nom, m.first_name as prenom,
                       a.status as statut, a.minutes as minutes, a.reason as motif,
                       r.last_name as par_nom, r.first_name as par_prenom
                  from monitor_attendance a
                  join training_session s on s.id = a.session_id
                  join training_group g on g.id = s.group_id
                  join club c on c.id = g.club_id
                  join monitor m on m.id = a.monitor_id
                  left join monitor r on r.id = a.recorded_by_id
                 where s.session_date >= ? and s.session_date <= ?
                   and c.id in (""" + places + """
                )
                 order by c.name, m.last_name, m.first_name, s.session_date, g.name
                """,
                (rs, index) -> new Ligne(
                        rs.getString("club"),
                        rs.getString("groupe"),
                        rs.getObject("jour", LocalDate.class),
                        rs.getString("nom"),
                        rs.getString("prenom"),
                        rs.getString("statut"),
                        rs.getObject("minutes") == null ? null : rs.getInt("minutes"),
                        rs.getString("par_nom") == null ? ""
                                : rs.getString("par_nom") + " " + rs.getString("par_prenom"),
                        rs.getString("motif") == null ? "" : rs.getString("motif")),
                parametres.toArray());
    }

    // -------------------------------------------------------------- libelles

    /** « 1 h 30 », « 45 min », vide si rien. Le meme rendu que dans l'appel. */
    static String duree(int minutes) {
        if (minutes <= 0) {
            return "";
        }
        int heures = minutes / 60;
        int reste = minutes % 60;
        if (heures == 0) {
            return reste + " min";
        }
        return reste == 0 ? heures + " h" : heures + " h " + String.format("%02d", reste);
    }

    /** 90 minutes valent 1,50 heure : arrondi au centieme, comme une paie. */
    static Double enHeures(int minutes) {
        if (minutes <= 0) {
            return null;
        }
        return Math.round(minutes * 100.0 / 60.0) / 100.0;
    }

    private static String statut(String code) {
        if (code == null) {
            return "";
        }
        return switch (code) {
            case "PRESENT" -> "Présent";
            case "ABSENT" -> "Absent";
            default -> "Non renseigné";
        };
    }

    private static String jour(LocalDate date) {
        return String.format("%02d/%02d/%d", date.getDayOfMonth(), date.getMonthValue(), date.getYear());
    }

    private static String jourDeSemaine(LocalDate date) {
        return fr.clubsportif.presences.domain.TrainingDays.label(date.getDayOfWeek());
    }

    private static String mois(int numero) {
        String nom = java.time.Month.of(numero).getDisplayName(TextStyle.SHORT, Locale.FRENCH);
        return nom.substring(0, 1).toUpperCase(Locale.FRENCH) + nom.substring(1);
    }

    private static String libelle(YearMonth mois) {
        String nom = mois.getMonth().getDisplayName(TextStyle.FULL, Locale.FRENCH);
        return nom + " " + mois.getYear();
    }
}
