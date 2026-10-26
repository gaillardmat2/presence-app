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
    private final ConventionVolontariatService conventions;

    public PayrollExportService(JdbcTemplate jdbc, ConventionVolontariatService conventions) {
        this.jdbc = jdbc;
        this.conventions = conventions;
    }

    /** Une ligne de presence, telle qu'elle sort de la base. */
    private record Ligne(Long clubId, String club, String groupe, LocalDate date,
                         Long moniteurId, String nom, String prenom, String adresse,
                         Integer tauxCents, String compteVersement,
                         String statut, Integer minutes, String encodePar, String motif) {

        String moniteur() {
            return nom + " " + prenom;
        }
    }

    /**
     * A-t-il preste cette seance-la ?
     *
     * <h2>Pourquoi ce n'est plus « a-t-il des minutes »</h2>
     * Le critere etait la duree encodee, et il ecartait sans bruit tous ceux
     * dont personne n'avait rempli les cases : leur convention n'etait pas
     * ecrite, et rien dans le classeur ne signalait qu'elle manquait. Or la
     * duree se saisit sur la feuille d'appel par celui qui la tient — c'est
     * pourquoi ceux qui n'ont jamais active leur compte, et ne tiennent donc
     * jamais de feuille, etaient les premiers oublies.
     *
     * <p>Une presence declaree suffit desormais. Une duree encodee compte
     * aussi, <strong>quel que soit le statut</strong> — y compris « absent » :
     * certains clubs saisissent le temps sans toucher aux boutons, et un
     * moniteur marque absent dont on a malgre tout encode une heure et demie a
     * vraisemblablement preste cette heure et demie. Entre ne rien payer et
     * payer un temps qui figure noir sur blanc dans la base, le second se
     * corrige a la relecture ; le premier ne se voit jamais.</p>
     */
    private static boolean aPreste(Ligne ligne) {
        return (ligne.minutes() != null && ligne.minutes() > 0)
                || "PRESENT".equals(ligne.statut());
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
     * Un mois : les conventions de volontariat, et de quoi les justifier.
     *
     * <h2>Ce que ce classeur est devenu</h2>
     * Il rendait un tableau de prestations, a charge du tresorier d'en tirer
     * les conventions a la main dans un autre fichier. Ce report etait le seul
     * travail penible du mois, et le seul endroit ou une erreur pouvait passer
     * inapercue. Le classeur rend donc desormais les <strong>conventions
     * elles-memes</strong> : une console recapitulative, puis un onglet
     * signable par volontaire.
     *
     * <p>Le recapitulatif et le detail restent en fin de classeur, a la demande
     * du club : ce sont eux qui justifient un chiffre conteste, et ils disent
     * des choses qu'une convention ne dit pas — le groupe encadre, qui a
     * encode, un motif d'absence.</p>
     *
     * <p>Toute seance prestee donne lieu a une convention, que sa duree ait ete
     * encodee ou non, et que le moniteur ait active son compte ou non : voir
     * {@link #aPreste(Ligne)}.</p>
     */
    @Transactional(readOnly = true)
    public byte[] mois(List<Club> clubs, YearMonth mois) {
        List<Ligne> lignes = lire(clubs, mois.atDay(1), mois.atEndOfMonth());
        XlsxWriter classeur = new XlsxWriter();

        // Une convention engage UNE organisation : elle se construit donc club
        // par club, meme quand l'export en couvre plusieurs.
        for (Club club : clubs) {
            List<ConventionVolontariatService.Prestation> prestations = new ArrayList<>();
            for (Ligne ligne : lignes) {
                if (!club.getId().equals(ligne.clubId())) {
                    continue;
                }
                int minutes = ligne.minutes() == null ? 0 : ligne.minutes();
                if (!aPreste(ligne)) {
                    continue;
                }
                prestations.add(new ConventionVolontariatService.Prestation(
                        ligne.moniteurId(), ligne.nom(), ligne.prenom(), ligne.adresse(),
                        ligne.tauxCents(), ligne.compteVersement(), ligne.date(), minutes));
            }
            conventions.ecrire(classeur, club, mois, prestations);
        }

        recapitulatif(classeur, lignes, "Prestations de " + libelle(mois),
                mois.atDay(1), mois.atEndOfMonth());
        detail(classeur, lignes);
        return classeur.enOctets();
    }

    /**
     * Une annee civile, du 1er janvier au 31 decembre.
     *
     * <p>Pas de conventions ici : une convention de volontariat se signe par
     * mois, et douze mois empiles sur un seul onglet ne se signent pas. Cet
     * export garde donc sa forme — recapitulatif, ventilation par mois,
     * detail — et repond a une autre question : ou est passe le budget.</p>
     */
    @Transactional(readOnly = true)
    public byte[] annee(List<Club> clubs, int annee) {
        List<Ligne> lignes = lire(clubs, LocalDate.of(annee, 1, 1), LocalDate.of(annee, 12, 31));
        XlsxWriter classeur = new XlsxWriter();

        recapitulatif(classeur, lignes, "Prestations " + annee,
                LocalDate.of(annee, 1, 1), LocalDate.of(annee, 12, 31));
        parMois(classeur, lignes, annee);
        detail(classeur, lignes);
        return classeur.enOctets();
    }

    public String nomDeFichier(YearMonth mois) {
        return "prestations-" + mois + ".xlsx";
    }

    public String nomDeFichier(int annee) {
        return "prestations-" + annee + ".xlsx";
    }

    /**
     * Le recapitulatif. Une ligne par moniteur et par club : la meme personne
     * peut encadrer dans deux clubs, et deux paies distinctes en decoulent.
     */
    private void recapitulatif(XlsxWriter classeur, List<Ligne> lignes, String titre,
                               LocalDate debut, LocalDate fin) {

        XlsxWriter.Feuille feuille = classeur.feuille("Récapitulatif")
                .impression(XlsxWriter.Impression.a4Portrait())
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
                .impression(XlsxWriter.Impression.a4Paysage())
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
                .impression(XlsxWriter.Impression.a4Paysage())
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

        // L'identite vient de la personne quand il y en a une, et des colonnes
        // recopiees sur la fiche sinon : une fiche anterieure a V12 n'a pas de
        // personne rattachee, et elle doit quand meme sortir sur la paie.
        return jdbc.query("""
                select c.id as club_id, c.name as club, g.name as groupe, s.session_date as jour,
                       m.id as moniteur_id,
                       coalesce(p.last_name, m.last_name) as nom,
                       coalesce(p.first_name, m.first_name) as prenom,
                       p.address as adresse,
                       m.hourly_rate_enc as taux, m.payout_iban_enc as compte,
                       a.status as statut, a.minutes as minutes, a.reason as motif,
                       r.last_name as par_nom, r.first_name as par_prenom
                  from monitor_attendance a
                  join training_session s on s.id = a.session_id
                  join training_group g on g.id = s.group_id
                  join club c on c.id = g.club_id
                  join monitor m on m.id = a.monitor_id
                  left join person p on p.id = m.person_id
                  left join monitor r on r.id = a.recorded_by_id
                 where s.session_date >= ? and s.session_date <= ?
                   and c.id in (""" + places + """
                )
                 order by c.name, nom, prenom, s.session_date, g.name
                """,
                (rs, index) -> new Ligne(
                        rs.getObject("club_id") == null ? null : rs.getLong("club_id"),
                        rs.getString("club"),
                        rs.getString("groupe"),
                        rs.getObject("jour", LocalDate.class),
                        rs.getObject("moniteur_id") == null ? null : rs.getLong("moniteur_id"),
                        rs.getString("nom"),
                        rs.getString("prenom"),
                        rs.getString("adresse"),
                        // Ces deux colonnes sont chiffrees : la requete les lit
                        // brutes, et on les ouvre ici. Une valeur ecrite avant
                        // le chiffrement traverse Coffre.dechiffrer() telle
                        // quelle, ce qui rend la reprise non bloquante.
                        tauxEnCentimes(rs.getString("taux")),
                        fr.clubsportif.presences.security.Coffre.dechiffrer(rs.getString("compte")),
                        rs.getString("statut"),
                        rs.getObject("minutes") == null ? null : rs.getInt("minutes"),
                        rs.getString("par_nom") == null ? ""
                                : rs.getString("par_nom") + " " + rs.getString("par_prenom"),
                        rs.getString("motif") == null ? "" : rs.getString("motif")),
                parametres.toArray());
    }

    // -------------------------------------------------------------- libelles

    /**
     * Le taux, tel qu'il sort d'une colonne chiffree. Une valeur illisible rend
     * null plutot que de faire tomber tout l'export : une convention sans
     * montant se voit et se corrige, un telechargement en erreur ne dit rien.
     */
    private static Integer tauxEnCentimes(String stocke) {
        if (stocke == null || stocke.isBlank()) {
            return null;
        }
        try {
            return Integer.valueOf(
                    fr.clubsportif.presences.security.Coffre.dechiffrer(stocke).trim());
        } catch (RuntimeException e) {
            return null;
        }
    }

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
