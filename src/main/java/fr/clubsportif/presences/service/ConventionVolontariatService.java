package fr.clubsportif.presences.service;

import fr.clubsportif.presences.domain.Club;
import fr.clubsportif.presences.domain.TrainingDays;
import fr.clubsportif.presences.service.XlsxWriter.Cell;
import fr.clubsportif.presences.service.XlsxWriter.Style;
import org.springframework.stereotype.Service;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.TextStyle;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeSet;

/**
 * Les conventions de volontariat d'un mois, un onglet par volontaire.
 *
 * <h2>D'ou vient ce document</h2>
 * Le club editait ces conventions dans un classeur tenu a la main : un onglet
 * par volontaire, l'identite de l'ASBL recopiee sur chacun, et les heures
 * reportees a la main depuis les feuilles d'appel. Le report etait le seul
 * travail penible, et le seul endroit ou une erreur pouvait se glisser sans
 * que personne ne la voie — l'application connait ces heures, elle les ecrit
 * donc elle-meme.
 *
 * <h2>Des formules, pas des resultats</h2>
 * Les totaux et les montants sont ecrits comme des <strong>formules</strong>,
 * pas comme des nombres figes. C'est une demande du club, et elle est fondee :
 * une convention se relit a deux, et il arrive qu'on corrige une heure au
 * moment de la signer. Avec des valeurs figees, il faudrait refaire l'addition
 * a la main — et c'est exactement la ou naissent les erreurs qu'on voulait
 * supprimer. Chaque formule porte tout de meme son resultat en cache, pour
 * qu'une visionneuse qui ne calcule pas affiche quand meme quelque chose.
 *
 * <h2>Pas d'heures, pas d'onglet</h2>
 * Un volontaire qui n'a rien preste ce mois-la n'a pas de convention a signer.
 * Son onglet n'est pas ecrit vide : il n'est pas ecrit du tout. Une convention
 * a zero euro se signerait aussi bien qu'une autre, et c'est precisement ce
 * qu'on ne veut pas voir circuler.
 */
@Service
public class ConventionVolontariatService {

    /** Une prestation, telle que le classeur en a besoin. */
    public record Prestation(Long moniteurId, String nom, String prenom, String adresse,
                             Integer tauxCents, String compteVersement, LocalDate date, int minutes) {

        String nomComplet() {
            String n = nom == null ? "" : nom.trim();
            String p = prenom == null ? "" : prenom.trim();
            return (n + " " + p).trim();
        }
    }

    /** Ce qu'on retient d'un volontaire, une fois ses prestations regroupees. */
    private record Volontaire(Long id, String nom, String prenom, String adresse, Integer tauxCents,
                              String compteVersement, Map<LocalDate, Integer> minutesParJour) {

        int minutesTotales() {
            int total = 0;
            for (int minutes : minutesParJour.values()) {
                total += minutes;
            }
            return total;
        }

        String nomComplet() {
            String n = nom == null ? "" : nom.trim();
            String p = prenom == null ? "" : prenom.trim();
            return (n + " " + p).trim();
        }

        String etiquette() {
            String p = prenom == null ? "" : prenom.trim();
            return p.isEmpty() ? (nom == null ? "Volontaire" : nom.trim()) : p;
        }
    }

    /**
     * Ecrit la console et les conventions dans le classeur.
     *
     * <p>Les feuilles sont ajoutees a la suite de ce que le classeur contient
     * deja : c'est l'appelant qui decide de l'ordre general.</p>
     */
    public void ecrire(XlsxWriter classeur, Club club, YearMonth mois, List<Prestation> prestations) {

        List<Volontaire> volontaires = regrouper(prestations);
        List<DayOfWeek> jours = colonnes(club, prestations);
        List<Semaine> semaines = semaines(mois);

        console(classeur, club, mois, volontaires, jours, semaines);
        for (Volontaire volontaire : volontaires) {
            convention(classeur, club, mois, volontaire, jours, semaines);
        }
    }

    // ------------------------------------------------------------- regroupement

    /**
     * Un volontaire par moniteur, ses minutes cumulees par jour — deux groupes
     * encadres le meme jour font une seule cellule, comme sur la feuille papier.
     * Ceux qui n'ont rien preste sont ecartes ici, et non plus loin : c'est la
     * seule facon d'etre sur qu'aucun onglet vide ne soit ecrit.
     */
    private List<Volontaire> regrouper(List<Prestation> prestations) {
        Map<Long, Volontaire> parMoniteur = new LinkedHashMap<>();
        for (Prestation p : prestations) {
            Volontaire volontaire = parMoniteur.computeIfAbsent(p.moniteurId(), id ->
                    new Volontaire(id, p.nom(), p.prenom(), p.adresse(), p.tauxCents(),
                            p.compteVersement(), new LinkedHashMap<>()));
            if (p.minutes() > 0) {
                volontaire.minutesParJour().merge(p.date(), p.minutes(), Integer::sum);
            }
        }
        List<Volontaire> retenus = new ArrayList<>();
        for (Volontaire volontaire : parMoniteur.values()) {
            if (volontaire.minutesTotales() > 0) {
                retenus.add(volontaire);
            }
        }
        return retenus;
    }

    /**
     * Les colonnes du tableau : les jours de cours du club, plus tout jour ou
     * quelqu'un a effectivement preste.
     *
     * <p>Les jours du club seuls auraient suffi au cas courant, et perdu en
     * silence les heures d'un stage tombant un mercredi — une heure prestee qui
     * n'apparait pas sur la convention est une heure non payee. L'union des
     * deux garantit qu'aucune n'est oubliee, et donne le meme tableau a tous
     * les volontaires du mois, ce qui les rend comparables.</p>
     */
    private List<DayOfWeek> colonnes(Club club, List<Prestation> prestations) {
        TreeSet<DayOfWeek> jours = new TreeSet<>(TrainingDays.parse(club.getTrainingDays()));
        for (Prestation p : prestations) {
            if (p.minutes() > 0) {
                jours.add(p.date().getDayOfWeek());
            }
        }
        if (jours.isEmpty()) {
            jours.add(DayOfWeek.SUNDAY);
        }
        return new ArrayList<>(jours);
    }

    /** Une semaine du mois : son numero d'ordre et son lundi. */
    private record Semaine(int rang, LocalDate lundi) { }

    /**
     * Les semaines que le mois traverse, du lundi de la premiere au lundi de la
     * derniere. Un mois commence rarement un lundi : la premiere semaine
     * deborde donc sur le mois precedent, et ses cases hors du mois restent
     * vides plutot que d'etre supprimees — une grille a trous se lit moins bien
     * qu'un calendrier complet.
     */
    private List<Semaine> semaines(YearMonth mois) {
        LocalDate premier = mois.atDay(1);
        LocalDate dernier = mois.atEndOfMonth();
        LocalDate lundi = premier.minusDays(premier.getDayOfWeek().getValue() - 1L);
        List<Semaine> semaines = new ArrayList<>();
        int rang = 1;
        while (!lundi.isAfter(dernier)) {
            semaines.add(new Semaine(rang++, lundi));
            lundi = lundi.plusWeeks(1);
        }
        return semaines;
    }

    // ------------------------------------------------------------------ console

    /**
     * La vue d'ensemble : une ligne par volontaire, une colonne par seance,
     * les heures en clair et le montant a droite.
     *
     * <p>C'est la feuille que le tresorier pose a cote de son extrait bancaire.
     * Elle ne sert pas a saisir — les conventions ne la lisent pas, chacune
     * porte ses propres chiffres — mais a verifier d'un coup d'oeil que le
     * total du mois est bien celui qu'on s'apprete a verser.</p>
     */
    private void console(XlsxWriter classeur, Club club, YearMonth mois, List<Volontaire> volontaires,
                         List<DayOfWeek> jours, List<Semaine> semaines) {

        List<LocalDate> dates = new ArrayList<>();
        for (Semaine semaine : semaines) {
            for (DayOfWeek jour : jours) {
                LocalDate date = semaine.lundi().plusDays(jour.getValue() - 1L);
                if (YearMonth.from(date).equals(mois)) {
                    dates.add(date);
                }
            }
        }
        dates.sort(null);

        int[] largeurs = new int[dates.size() + 3];
        largeurs[0] = 26;
        for (int i = 0; i < dates.size(); i++) {
            largeurs[i + 1] = 11;
        }
        largeurs[largeurs.length - 2] = 13;
        largeurs[largeurs.length - 1] = 14;

        XlsxWriter.Feuille feuille = classeur.feuille("Console")
                .sansEnteteEnPremiereLigne().largeurs(largeurs);

        feuille.ligne(Cell.texte("Volontariat — " + libelle(mois), Style.TITRE));
        feuille.ligne(Cell.texte(club.getComptesIntituleEffectif()));
        feuille.ligneVide();

        List<Cell> entete = new ArrayList<>();
        entete.add(Cell.entete("Volontaire"));
        for (LocalDate date : dates) {
            entete.add(Cell.entete(jourCourt(date)));
        }
        entete.add(Cell.entete("Total heures"));
        entete.add(Cell.entete("Montant"));
        feuille.ligne(entete.toArray(new Cell[0]));

        if (volontaires.isEmpty()) {
            feuille.ligne(Cell.texte("Aucune prestation de moniteur sur ce mois."));
            return;
        }

        int premiereLigne = feuille.nombreDeLignes() + 1;
        String colHeures = colonne(dates.size() + 1);
        String colMontant = colonne(dates.size() + 2);

        for (Volontaire volontaire : volontaires) {
            int ligne = feuille.nombreDeLignes() + 1;
            List<Cell> cellules = new ArrayList<>();
            cellules.add(Cell.texte(volontaire.nomComplet()));
            double heures = 0;
            for (LocalDate date : dates) {
                Integer minutes = volontaire.minutesParJour().get(date);
                heures += minutes == null ? 0 : minutes / 60.0;
                cellules.add(minutes == null ? Cell.vide() : Cell.decimal(arrondi(minutes / 60.0)));
            }
            String plage = colonne(1) + ligne + ":" + colonne(dates.size()) + ligne;
            cellules.add(Cell.formule("SUM(" + plage + ")", arrondi(heures)));
            Double montant = volontaire.tauxCents() == null
                    ? null : arrondi(heures * volontaire.tauxCents() / 100.0);
            cellules.add(volontaire.tauxCents() == null
                    ? Cell.texte("taux non renseigné", Style.ITALIQUE)
                    : Cell.formule(colHeures + ligne + "*" + montantDuTaux(volontaire), montant, Style.EURO));
            feuille.ligne(cellules.toArray(new Cell[0]));
        }

        int derniereLigne = feuille.nombreDeLignes();
        List<Cell> totaux = new ArrayList<>();
        totaux.add(Cell.gras("Total du mois"));
        for (int i = 0; i < dates.size(); i++) {
            totaux.add(Cell.vide());
        }
        totaux.add(Cell.formule("SUM(" + colHeures + premiereLigne + ":" + colHeures + derniereLigne + ")", null));
        totaux.add(Cell.formule("SUM(" + colMontant + premiereLigne + ":" + colMontant + derniereLigne + ")",
                null, Style.EURO));
        feuille.ligne(totaux.toArray(new Cell[0]));
    }

    /**
     * Le taux entre dans la formule comme un nombre ecrit, et non comme une
     * reference a une cellule d'un autre onglet : la console doit rester lisible
     * si on la detache du classeur, et un taux de 6 EUR ne se discute pas.
     */
    private String montantDuTaux(Volontaire volontaire) {
        return nombreFormule(volontaire.tauxCents() / 100.0);
    }

    // --------------------------------------------------------------- convention

    /**
     * La convention d'un volontaire. Elle suit le document que le club
     * utilisait : identite de l'organisation, identite du volontaire, tableau
     * des prestations, indemnites, assurance, secret professionnel, signatures.
     *
     * <p>Chaque ligne dont la donnee manque est <strong>sautee</strong> plutot
     * qu'ecrite vide : une convention avec « Assureur : » suivi de rien est un
     * document qu'on n'ose pas signer.</p>
     */
    private void convention(XlsxWriter classeur, Club club, YearMonth mois, Volontaire volontaire,
                            List<DayOfWeek> jours, List<Semaine> semaines) {

        XlsxWriter.Feuille f = classeur.feuille(volontaire.etiquette())
                .sansEnteteEnPremiereLigne()
                .largeurs(largeursConvention(jours.size()));

        f.ligne(Cell.texte("Convention de Volontariat", Style.TITRE));
        f.ligneVide();
        f.ligne(Cell.texte("Il a été convenu entre"));
        f.ligneVide();

        f.ligne(Cell.gras("Identité de l'organisation :"));
        champ(f, "Nom", club.getComptesIntituleEffectif());
        champ(f, "Siège social", club.getConventionSiege());
        champ(f, "Téléphone", club.getConventionTelephone());
        champ(f, "Courriel", club.getContactEmail());
        champ(f, "N° d'entreprise", club.getNumeroEntreprise());
        champ(f, "Statut juridique", club.getConventionStatut());
        champ(f, "But de l'organisation", club.getConventionBut());
        f.ligneVide();

        f.ligne(Cell.texte("et"));
        f.ligneVide();
        f.ligne(Cell.gras("Identité du volontaire :"));
        f.ligne(Cell.texte("Nom"), Cell.texte(volontaire.nom()),
                Cell.vide(), Cell.texte("Prénom"), Cell.texte(volontaire.prenom()));
        champ(f, "Adresse", volontaire.adresse());
        f.ligneVide();

        f.ligne(Cell.texte("d'organiser une activité volontaire dont les modalités, conformément aux droits"));
        f.ligne(Cell.texte("des volontaires, sont définies comme suit :"));
        f.ligneVide();
        champ(f, "Nature de l'activité", club.getConventionActivite());
        champ(f, "Lieu d'exécution", club.getConventionLieu());
        f.ligne(Cell.texte("Date(s) et horaire(s) de l'activité : " + libelle(mois)));
        f.ligneVide();

        Reperes reperes = tableau(f, volontaire, jours, semaines, mois);
        f.ligneVide();

        indemnites(f, reperes);
        assurance(f, club);
        secretEtSignatures(f, club, volontaire);
    }

    /** Les deux references dont le reste de la convention a besoin. */
    private record Reperes(String taux, String montantTotal) { }

    /**
     * Le tableau des prestations. Une paire de lignes par semaine : les dates,
     * puis les heures. C'est la disposition du document d'origine, et elle vaut
     * mieux qu'une liste — on y relit un mois comme on relit un calendrier.
     *
     * <p>Les references de cellules sont <strong>rendues</strong> et non
     * retenues dans un champ : ce service est un singleton Spring, et deux
     * exports simultanes se marcheraient dessus.</p>
     */
    private Reperes tableau(XlsxWriter.Feuille f, Volontaire volontaire, List<DayOfWeek> jours,
                            List<Semaine> semaines, YearMonth mois) {

        int ligneEntete = f.nombreDeLignes() + 1;
        int colTotalHeures = jours.size() + 1;
        int colMontant = jours.size() + 2;
        // +3 est la colonne de respiration, +4 le libelle « Indemnite horaire »,
        // +5 la cellule qui porte reellement le taux. C'est celle-la que visent
        // les formules — viser le libelle multipliait les heures par du texte.
        int colTaux = jours.size() + 5;

        // Le taux vit dans UNE cellule, a droite de l'en-tete, et toutes les
        // formules la visent en absolu. Corriger un taux au moment de signer
        // remet donc toute la convention d'aplomb — ce qui est precisement ce
        // qu'on attend d'un classeur plutot que d'un PDF.
        String refTaux = "$" + colonne(colTaux) + "$" + ligneEntete;

        List<Cell> entete = new ArrayList<>();
        entete.add(Cell.entete("Semaine"));
        for (DayOfWeek jour : jours) {
            entete.add(Cell.entete(nomDuJour(jour)));
        }
        entete.add(Cell.entete("Total heures"));
        entete.add(Cell.entete("Montant"));
        entete.add(Cell.vide());
        entete.add(Cell.gras("Indemnité horaire"));
        entete.add(volontaire.tauxCents() == null
                ? Cell.texte("à compléter", Style.ITALIQUE)
                : Cell.euros(volontaire.tauxCents() / 100.0));
        f.ligne(entete.toArray(new Cell[0]));

        List<Integer> lignesDeTotal = new ArrayList<>();

        for (Semaine semaine : semaines) {
            List<Cell> dates = new ArrayList<>();
            dates.add(Cell.texte("Semaine " + semaine.rang()));
            for (DayOfWeek jour : jours) {
                LocalDate date = semaine.lundi().plusDays(jour.getValue() - 1L);
                dates.add(YearMonth.from(date).equals(mois) ? Cell.date(date) : Cell.vide());
            }
            f.ligne(dates.toArray(new Cell[0]));

            int ligne = f.nombreDeLignes() + 1;
            List<Cell> heures = new ArrayList<>();
            heures.add(Cell.texte("Heures"));
            double totalSemaine = 0;
            for (DayOfWeek jour : jours) {
                LocalDate date = semaine.lundi().plusDays(jour.getValue() - 1L);
                Integer minutes = YearMonth.from(date).equals(mois)
                        ? volontaire.minutesParJour().get(date) : null;
                totalSemaine += minutes == null ? 0 : minutes / 60.0;
                heures.add(minutes == null ? Cell.vide() : Cell.decimal(arrondi(minutes / 60.0)));
            }
            String plage = colonne(1) + ligne + ":" + colonne(jours.size()) + ligne;
            heures.add(Cell.formule("SUM(" + plage + ")", arrondi(totalSemaine)));
            Double montant = volontaire.tauxCents() == null
                    ? null : arrondi(totalSemaine * volontaire.tauxCents() / 100.0);
            heures.add(Cell.formule(colonne(colTotalHeures) + ligne + "*" + refTaux, montant, Style.EURO));
            f.ligne(heures.toArray(new Cell[0]));
            lignesDeTotal.add(ligne);
        }

        int ligneTotal = f.nombreDeLignes() + 1;
        List<Cell> total = new ArrayList<>();
        total.add(Cell.gras("Total du mois"));
        for (int i = 0; i < jours.size(); i++) {
            total.add(Cell.vide());
        }
        total.add(Cell.formule(somme(colonne(colTotalHeures), lignesDeTotal),
                arrondi(volontaire.minutesTotales() / 60.0), Style.GRAS));
        Double montantTotal = volontaire.tauxCents() == null ? null
                : arrondi(volontaire.minutesTotales() / 60.0 * volontaire.tauxCents() / 100.0);
        total.add(Cell.formule(somme(colonne(colMontant), lignesDeTotal), montantTotal, Style.EURO));
        f.ligne(total.toArray(new Cell[0]));

        return new Reperes(refTaux, "$" + colonne(colMontant) + "$" + ligneTotal);
    }

    /**
     * « SUM(F12,F14,F16) » plutot que « SUM(F12:F16) » : une ligne sur deux
     * porte des dates, et les additionner donnerait des nombres de jours.
     */
    private String somme(String colonne, List<Integer> lignes) {
        StringBuilder formule = new StringBuilder("SUM(");
        for (int i = 0; i < lignes.size(); i++) {
            if (i > 0) {
                formule.append(",");
            }
            formule.append(colonne).append(lignes.get(i));
        }
        return formule.append(")").toString();
    }

    private void indemnites(XlsxWriter.Feuille f, Reperes reperes) {
        f.ligne(Cell.gras("Indemnités – remboursement des frais :"));
        f.ligneVide();
        f.ligne(Cell.texte("L'organisation ne prévoit aucune indemnité pour l'exercice de l'activité à titre"));
        f.ligne(Cell.texte("volontaire, à l'exception et dans les limites reprises ci-après :"));
        f.ligneVide();
        f.ligne(Cell.texte("•  L'organisation reverse au volontaire une indemnité forfaitaire pour l'activité"));
        // Le montant n'est pas recopie : il POINTE sur le total du tableau.
        // Corriger une heure plus haut corrige donc aussi la phrase qui engage
        // l'association — c'est tout l'interet d'un classeur vivant.
        f.ligne(Cell.texte("   prestée, dont le montant total est de"),
                Cell.formule(reperes.montantTotal(), null, Style.EURO));
        f.ligne(Cell.texte("   Ce montant ne sera pas considéré comme une rémunération s'il ne dépasse pas les"));
        f.ligne(Cell.texte("   montants maximums prévus par la loi. Ce montant est indexé chaque année."));
        f.ligneVide();
        f.ligne(Cell.texte("•  L'organisation rembourse les frais réellement supportés par le volontaire sur"));
        f.ligne(Cell.texte("   base de documents probants."));
        f.ligneVide();
        f.ligne(Cell.texte("Le volontaire est expressément informé qu'il ne peut cumuler des indemnités —"));
        f.ligne(Cell.texte("en ce compris perçues auprès de tiers — forfaitaires qui entraîneraient un"));
        f.ligne(Cell.texte("dépassement des montants mentionnés à l'article 10 de la loi du 3 juillet 2005"));
        f.ligne(Cell.texte("relative au droit des volontaires, et qu'il a été convenu qu'un éventuel"));
        f.ligne(Cell.texte("dépassement l'entraînerait à indemniser l'organisation des conséquences"));
        f.ligne(Cell.texte("dommageables qui en découleraient."));
        f.ligneVide();
    }

    private void assurance(XlsxWriter.Feuille f, Club club) {
        f.ligne(Cell.gras("Assurance(s) :"));
        f.ligneVide();
        f.ligne(Cell.texte("Le volontaire est couvert par une assurance couvrant la responsabilité"));
        f.ligne(Cell.texte("extracontractuelle de l'organisation, telle que le prévoit la loi du 3 juillet 2005"));
        f.ligne(Cell.texte("relative aux droits des volontaires, dont les modalités sont fixées par les arrêtés"));
        f.ligne(Cell.texte("royaux des 19 et 21 décembre 2006."));
        f.ligneVide();
        champ(f, "Nom de l'assureur", club.getConventionAssureur());
        champ(f, "N° de police", club.getConventionPolice());
        f.ligneVide();
    }

    private void secretEtSignatures(XlsxWriter.Feuille f, Club club, Volontaire volontaire) {
        f.ligne(Cell.gras("Secret professionnel :"));
        f.ligneVide();
        f.ligne(Cell.texte("Le volontaire est soumis au respect du secret professionnel tel que prévu par le"));
        f.ligne(Cell.texte("Code pénal art. 458 dans le cadre de l'activité visée par la présente convention,"));
        f.ligne(Cell.texte("et est conscient des conséquences pénales en cas d'infraction."));
        f.ligneVide();

        // Les deux comptes, nommes. Celui de l'organisation dit d'ou part
        // l'argent, celui du volontaire ou il arrive : les confondre sur un
        // document qui engage les deux parties serait la pire des economies.
        if (nonVide(club.getIban()) || nonVide(volontaire.compteVersement())) {
            f.ligne(Cell.gras("Divers"));
            f.ligneVide();
            champ(f, "Compte de l'organisation", club.getIban());
            champ(f, "Compte du volontaire", volontaire.compteVersement());
            f.ligneVide();
        }

        f.ligne(Cell.texte("Fait en deux exemplaires à "
                + (nonVide(club.getCity()) ? club.getCity() : "…") + ", le"),
                Cell.date(LocalDate.now()));
        f.ligneVide();
        f.ligneVide();
        f.ligne(Cell.texte("Le volontaire,"), Cell.vide(), Cell.vide(), Cell.texte("L'organisation,"));
        f.ligne(Cell.texte(volontaire.nomComplet()));
    }

    // ----------------------------------------------------------------- outils

    /** Une ligne « libelle : valeur », ou rien du tout si la valeur manque. */
    private void champ(XlsxWriter.Feuille f, String libelle, String valeur) {
        if (nonVide(valeur)) {
            f.ligne(Cell.texte(libelle), Cell.texte(valeur));
        }
    }

    private static boolean nonVide(String valeur) {
        return valeur != null && !valeur.isBlank();
    }

    private static int[] largeursConvention(int nombreDeJours) {
        int[] largeurs = new int[nombreDeJours + 6];
        largeurs[0] = 22;
        for (int i = 1; i <= nombreDeJours; i++) {
            largeurs[i] = 13;
        }
        largeurs[nombreDeJours + 1] = 13;
        largeurs[nombreDeJours + 2] = 13;
        largeurs[nombreDeJours + 3] = 3;
        largeurs[nombreDeJours + 4] = 18;
        largeurs[nombreDeJours + 5] = 13;
        return largeurs;
    }

    /** Arrondi au centieme : une paie ne se discute pas plus finement. */
    private static Double arrondi(double valeur) {
        return Math.round(valeur * 100.0) / 100.0;
    }

    /** Le point decimal, toujours : une formule Excel ne connait pas la virgule. */
    private static String nombreFormule(double valeur) {
        return String.format(Locale.ROOT, "%.4f", valeur);
    }

    private static String nomDuJour(DayOfWeek jour) {
        String nom = jour.getDisplayName(TextStyle.FULL, Locale.FRENCH);
        return nom.substring(0, 1).toUpperCase(Locale.FRENCH) + nom.substring(1);
    }

    private static String jourCourt(LocalDate date) {
        String jour = date.getDayOfWeek().getDisplayName(TextStyle.SHORT, Locale.FRENCH);
        return jour + " " + String.format("%02d/%02d", date.getDayOfMonth(), date.getMonthValue());
    }

    private static String libelle(YearMonth mois) {
        String nom = mois.getMonth().getDisplayName(TextStyle.FULL, Locale.FRENCH);
        return nom + " " + mois.getYear();
    }

    private static String colonne(int index) {
        StringBuilder nom = new StringBuilder();
        int reste = index;
        while (reste >= 0) {
            nom.insert(0, (char) ('A' + reste % 26));
            reste = reste / 26 - 1;
        }
        return nom.toString();
    }
}
