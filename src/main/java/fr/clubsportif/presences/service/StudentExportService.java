package fr.clubsportif.presences.service;

import fr.clubsportif.presences.domain.Club;
import fr.clubsportif.presences.domain.CotisationPayee;
import fr.clubsportif.presences.domain.Season;
import fr.clubsportif.presences.domain.Student;
import fr.clubsportif.presences.domain.TrainingGroup;
import fr.clubsportif.presences.repository.CotisationPayeeRepository;
import fr.clubsportif.presences.repository.StudentRepository;
import fr.clubsportif.presences.service.XlsxWriter.Cell;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.text.Normalizer;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * La liste des eleves d'un groupe, en classeur ou sur papier.
 *
 * <h2>Un onglet par groupe</h2>
 * Le fichier d'un club reprend chaque groupe sur son propre onglet, precede
 * d'un recapitulatif. Une seule feuille avec une colonne « groupe » aurait
 * oblige le secretariat a filtrer avant d'imprimer la liste du mardi — ce qui
 * est justement le geste que ce fichier doit eviter.
 *
 * <h2>Les retires n'y sont pas</h2>
 * La liste dit qui s'entraine aujourd'hui. Un eleve retire du groupe garde son
 * registre, mais il n'a pas sa place sur la feuille du tapis ni dans le
 * fichier du secretariat : son nom ferait appeler quelqu'un qui ne vient plus.
 */
@Service
public class StudentExportService {

    /** Ce que porte chaque ligne, dans cet ordre, au classeur comme au papier. */
    public static final List<String> COLONNES = List.of(
            "Nom", "Prénom", "Naissance", "Grade", "Jours",
            "Responsable légal", "Téléphone", "E-mail", "Cotisation");

    /** Un groupe et ses eleves : ce que le classeur et la page d'impression lisent. */
    public record Bloc(TrainingGroup groupe, List<Ligne> lignes) {

        public TrainingGroup getGroupe() {
            return groupe;
        }

        public List<Ligne> getLignes() {
            return lignes;
        }

        public int getNombre() {
            return lignes.size();
        }
    }

    /** Un eleve, deja mis en forme : le gabarit n'a plus de calcul a faire. */
    public record Ligne(Student eleve, boolean cotisationPayee) {

        public Student getEleve() {
            return eleve;
        }

        public boolean isCotisationPayee() {
            return cotisationPayee;
        }

        public String getNaissance() {
            LocalDate naissance = eleve.getBirthDate();
            return naissance == null ? "" : String.format("%02d/%02d/%d",
                    naissance.getDayOfMonth(), naissance.getMonthValue(), naissance.getYear());
        }

        public String getResponsable() {
            return valeur(eleve.getGuardianName());
        }

        public String getTelephone() {
            String telephone = eleve.getGuardianPhone();
            return valeur(telephone == null || telephone.isBlank() ? eleve.getStudentPhone() : telephone);
        }

        public String getCourriel() {
            String courriel = eleve.getGuardianEmail();
            return valeur(courriel == null || courriel.isBlank() ? eleve.getStudentEmail() : courriel);
        }

        public String getGrade() {
            return valeur(eleve.getBeltLabel());
        }

        public String getJours() {
            return valeur(eleve.getDaysLabel());
        }

        public String getCotisation() {
            return cotisationPayee ? "Payée" : "Non payée";
        }

        private static String valeur(String texte) {
            return texte == null ? "" : texte;
        }
    }

    private final StudentRepository students;
    private final CotisationPayeeRepository cotisations;

    public StudentExportService(StudentRepository students, CotisationPayeeRepository cotisations) {
        this.students = students;
        this.cotisations = cotisations;
    }

    // ------------------------------------------------------------- lecture

    /** Les eleves actifs d'un groupe, avec leur cotisation de la saison. */
    @Transactional(readOnly = true)
    public Bloc bloc(TrainingGroup groupe, int saison) {
        Set<Long> payees = payeesDuClub(groupe.getClub().getId(), saison);
        List<Ligne> lignes = new ArrayList<>();
        for (Student eleve : students.findByGroupAndActiveTrueOrderByLastNameAscFirstNameAsc(groupe)) {
            lignes.add(new Ligne(eleve, payees.contains(eleve.getId())));
        }
        return new Bloc(groupe, lignes);
    }

    /** Tous les groupes actifs d'un club, dans l'ordre d'affichage. */
    @Transactional(readOnly = true)
    public List<Bloc> blocs(List<TrainingGroup> groupes, int saison) {
        List<Bloc> blocs = new ArrayList<>();
        for (TrainingGroup groupe : groupes) {
            blocs.add(bloc(groupe, saison));
        }
        return blocs;
    }

    private Set<Long> payeesDuClub(Long clubId, int saison) {
        Set<Long> payees = new HashSet<>();
        for (CotisationPayee paiement : cotisations.duClub(clubId, saison)) {
            payees.add(paiement.getStudent().getId());
        }
        return payees;
    }

    // ------------------------------------------------------------ classeur

    /**
     * Le classeur. Un onglet par groupe, et un recapitulatif en tete des qu'il
     * y a plus d'un groupe : sans lui, compter les eleves d'un club obligerait
     * a ouvrir chaque onglet et a additionner de tete.
     */
    public byte[] classeur(Club club, List<Bloc> blocs, int saison) {
        XlsxWriter classeur = new XlsxWriter();

        // Le recapitulatif vient en tete mais compte les lignes des onglets de
        // groupe : il est cree d'abord, et rempli une fois ceux-ci ecrits.
        XlsxWriter.Feuille resume = null;
        if (blocs.size() > 1) {
            resume = classeur.feuille("Récapitulatif").sansEnteteEnPremiereLigne()
                    .impression(XlsxWriter.Impression.a4Portrait());
            resume.largeurs(34, 14, 26);
            resume.ligne(Cell.gras(club.getName() + " — élèves par groupe"));
            resume.ligne(Cell.texte("Saison " + Season.label(saison)));
            resume.ligneVide();
            resume.entete("Groupe", "Élèves", "Horaire");
        }

        List<Cell[]> lignesDuResume = new ArrayList<>();
        for (Bloc bloc : blocs) {
            XlsxWriter.Feuille feuille = classeur.feuille(bloc.getGroupe().getName())
                    // Neuf colonnes, dont l'e-mail : couchee, sinon la moitie
                    // part sur une deuxieme page.
                    .impression(XlsxWriter.Impression.a4Paysage())
                    .largeurs(20, 18, 12, 18, 22, 26, 16, 30, 14);
            feuille.entete(COLONNES.toArray(new String[0]));
            for (Ligne ligne : bloc.getLignes()) {
                feuille.ligne(
                        Cell.texte(texte(ligne.getEleve().getLastName())),
                        Cell.texte(texte(ligne.getEleve().getFirstName())),
                        Cell.texte(ligne.getNaissance()),
                        Cell.texte(ligne.getGrade()),
                        Cell.texte(ligne.getJours()),
                        Cell.texte(ligne.getResponsable()),
                        Cell.texte(ligne.getTelephone()),
                        Cell.texte(ligne.getCourriel()),
                        Cell.texte(ligne.getCotisation()));
            }
            if (bloc.getLignes().isEmpty()) {
                feuille.ligne(Cell.texte("Aucun élève actif dans ce groupe"));
            }
            // Une ligne par eleve sous l'en-tete : le nombre d'eleves est le
            // nombre de noms de la colonne A.
            int n = bloc.getLignes().size();
            lignesDuResume.add(new Cell[]{
                    Cell.texte(bloc.getGroupe().getName()),
                    n == 0 ? Cell.nombre(0)
                            : Cell.formule("COUNTA(" + XlsxWriter.ref(feuille, "$A$2:$A$" + (n + 1)) + ")",
                            n, XlsxWriter.Style.NORMAL),
                    Cell.texte(texte(bloc.getGroupe().getScheduleLabel()))});
        }

        if (resume != null) {
            int premiere = resume.nombreDeLignes() + 1;
            int total = 0;
            for (Cell[] ligne : lignesDuResume) {
                resume.ligne(ligne);
            }
            for (Bloc bloc : blocs) {
                total += bloc.getNombre();
            }
            int derniere = resume.nombreDeLignes();
            resume.ligne(Cell.gras("Total"),
                    Cell.formule("SUM(B" + premiere + ":B" + derniere + ")", total, XlsxWriter.Style.GRAS),
                    Cell.vide());
        }
        return classeur.enOctets();
    }

    /**
     * Le nom du fichier telecharge.
     *
     * <p>Sans accent ni espace : un nom de fichier traverse un navigateur, un
     * client de messagerie et parfois un partage Windows, et chacun a sa propre
     * idee de ce qu'il faut faire d'un « é ».</p>
     */
    public String nomDeFichier(String quoi, int saison) {
        String base = Normalizer.normalize(quoi == null ? "eleves" : quoi, Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "")
                .replaceAll("[^A-Za-z0-9]+", "-")
                .replaceAll("(^-|-$)", "")
                .toLowerCase();
        if (base.isBlank()) {
            base = "eleves";
        }
        return "eleves-" + base + "-" + Season.label(saison) + ".xlsx";
    }

    private static String texte(String valeur) {
        return valeur == null ? "" : valeur;
    }
}
