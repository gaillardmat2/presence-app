package fr.clubsportif.presences.service;

import fr.clubsportif.presences.domain.CotisationPayee;
import fr.clubsportif.presences.domain.Monitor;
import fr.clubsportif.presences.domain.Season;
import fr.clubsportif.presences.domain.Student;
import fr.clubsportif.presences.repository.CotisationPayeeRepository;
import fr.clubsportif.presences.repository.StudentRepository;
import fr.clubsportif.presences.security.AccessGuard;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Qui a paye sa cotisation, saison par saison : un oui ou un non.
 *
 * <h2>Pourquoi si simple</h2>
 * Le club a demande un oui ou un non coche a la main, et le retrait de l'ecran
 * qui deduisait le « paye » des versements du livre. Pas de montant, pas de
 * rapprochement bancaire : une ligne dans {@code cotisation_payee} dit « paye »,
 * son absence dit « non ».
 *
 * <h2>La saison suivante s'ouvre en juin</h2>
 * Certains membres paient la saison prochaine des le mois de juin, alors que
 * la saison en cours court jusqu'a fin aout. A partir du 1er juin, la saison
 * suivante est donc proposee en plus de la courante — et la courante reste le
 * choix par defaut, puisque c'est encore elle qui se joue sur le tapis.
 */
@Service
public class CotisationService {

    /** Combien de mois avant son debut une saison accepte deja des paiements. */
    static final int OUVERTURE_ANTICIPEE_MOIS = 3;

    private static final DateTimeFormatter JOUR =
            DateTimeFormatter.ofPattern("dd/MM/yyyy").withZone(ZoneId.of("Europe/Brussels"));

    public enum Filtre {
        TOUS, PAYES, NON_PAYES;

        public static Filtre parse(String valeur) {
            if (valeur == null) {
                return TOUS;
            }
            return switch (valeur) {
                case "payes" -> PAYES;
                case "non-payes" -> NON_PAYES;
                default -> TOUS;
            };
        }

        /** La valeur qui voyage dans l'adresse. */
        public String getCle() {
            return switch (this) {
                case PAYES -> "payes";
                case NON_PAYES -> "non-payes";
                case TOUS -> "tous";
            };
        }
    }

    /** Une ligne de l'ecran : un eleve et son paiement, s'il existe. */
    public record Ligne(Student eleve, CotisationPayee paiement) {

        public boolean isPaye() {
            return paiement != null;
        }

        public Student getEleve() {
            return eleve;
        }

        public String getNom() {
            return eleve.getFullName();
        }

        /** « le 12/06/2026 par Marie Dupont », ou rien. */
        public String getDetail() {
            if (paiement == null) {
                return "";
            }
            String quand = "le " + JOUR.format(paiement.getMarkedAt());
            Monitor qui = paiement.getMarkedBy();
            return qui == null ? quand : quand + " par " + qui.getFullName();
        }
    }

    /** L'etat d'une saison, deja filtre, avec les compteurs de la liste entiere. */
    public record Etat(List<Ligne> lignes, int total, int payes) {

        public List<Ligne> getLignes() {
            return lignes;
        }

        public int getTotal() {
            return total;
        }

        public int getPayes() {
            return payes;
        }

        public int getNonPayes() {
            return total - payes;
        }
    }

    /** Le statut d'un eleve pour une saison, pour sa fiche. */
    public record Statut(int saison, boolean paye, String detail) {

        public int getSaison() {
            return saison;
        }

        public String getLibelle() {
            return Season.label(saison);
        }

        public boolean isPaye() {
            return paye;
        }

        public String getDetail() {
            return detail;
        }
    }

    private final CotisationPayeeRepository paiements;
    private final StudentRepository students;
    private final AccessGuard guard;

    public CotisationService(CotisationPayeeRepository paiements,
                             StudentRepository students,
                             AccessGuard guard) {
        this.paiements = paiements;
        this.students = students;
        this.guard = guard;
    }

    // --------------------------------------------------------------- saisons

    /** La saison suivante, si elle accepte deja des paiements ; sinon null. */
    public static Integer saisonSuivanteOuverte(LocalDate aujourdHui) {
        int suivante = Season.of(aujourdHui) + 1;
        LocalDate ouverture = Season.debut(suivante).minusMonths(OUVERTURE_ANTICIPEE_MOIS);
        return aujourdHui.isBefore(ouverture) ? null : suivante;
    }

    /** Les saisons du selecteur : la suivante des juin, puis la courante et les precedentes. */
    public List<Integer> saisons() {
        List<Integer> saisons = new ArrayList<>();
        Integer suivante = saisonSuivanteOuverte(LocalDate.now());
        if (suivante != null) {
            saisons.add(suivante);
        }
        saisons.addAll(Season.recentes());
        return saisons;
    }

    /** La saison demandee si elle est proposee, la courante sinon. */
    public int saison(Integer demandee) {
        return demandee != null && saisons().contains(demandee) ? demandee : Season.courante();
    }

    // ------------------------------------------------------------------ etat

    /**
     * Les eleves d'un club pour une saison.
     *
     * <p>Les eleves actifs, plus ceux qui ont paye cette saison-la et sont
     * partis depuis : sans eux, une saison passee se lirait comme si personne
     * n'avait jamais paye.</p>
     */
    @Transactional(readOnly = true)
    public Etat etat(Long clubId, int saison, Long groupId, Filtre filtre) {
        guard.requireClubAccess(clubId);

        Map<Long, CotisationPayee> parEleve = new HashMap<>();
        for (CotisationPayee paiement : paiements.duClub(clubId, saison)) {
            parEleve.put(paiement.getStudent().getId(), paiement);
        }

        Map<Long, Student> eleves = new LinkedHashMap<>();
        for (Student eleve : students.actifsDuClub(clubId)) {
            eleves.put(eleve.getId(), eleve);
        }
        for (CotisationPayee paiement : parEleve.values()) {
            eleves.putIfAbsent(paiement.getStudent().getId(), paiement.getStudent());
        }

        List<Ligne> toutes = new ArrayList<>();
        for (Student eleve : eleves.values()) {
            if (groupId != null && !groupId.equals(eleve.getGroup().getId())) {
                continue;
            }
            toutes.add(new Ligne(eleve, parEleve.get(eleve.getId())));
        }
        toutes.sort(Comparator
                .comparing((Ligne l) -> texte(l.eleve().getLastName()), String.CASE_INSENSITIVE_ORDER)
                .thenComparing(l -> texte(l.eleve().getFirstName()), String.CASE_INSENSITIVE_ORDER));

        int payes = 0;
        List<Ligne> retenues = new ArrayList<>();
        for (Ligne ligne : toutes) {
            if (ligne.isPaye()) {
                payes++;
            }
            if (filtre == Filtre.TOUS
                    || (filtre == Filtre.PAYES && ligne.isPaye())
                    || (filtre == Filtre.NON_PAYES && !ligne.isPaye())) {
                retenues.add(ligne);
            }
        }
        return new Etat(retenues, toutes.size(), payes);
    }

    /** La courante, et la suivante des juin : ce qu'on coche sur une fiche. */
    @Transactional(readOnly = true)
    public List<Statut> statutsDe(Student eleve) {
        guard.requireClubAccess(eleve.getGroup().getClub().getId());
        List<Integer> saisons = new ArrayList<>();
        Integer suivante = saisonSuivanteOuverte(LocalDate.now());
        if (suivante != null) {
            saisons.add(suivante);
        }
        saisons.add(Season.courante());

        Map<Integer, CotisationPayee> parSaison = new HashMap<>();
        for (CotisationPayee paiement : paiements.findByStudent_Id(eleve.getId())) {
            parSaison.put(paiement.getSeason(), paiement);
        }
        List<Statut> statuts = new ArrayList<>();
        for (int saison : saisons) {
            CotisationPayee paiement = parSaison.get(saison);
            statuts.add(new Statut(saison, paiement != null,
                    paiement == null ? "" : new Ligne(eleve, paiement).getDetail()));
        }
        return statuts;
    }

    // --------------------------------------------------------------- marquer

    /**
     * Coche ou decoche. Idempotent : cocher un eleve deja marque ne change ni
     * la date ni l'auteur, qui disent quand le paiement a ete constate.
     */
    @Transactional
    public Student marquer(Long studentId, int saison, boolean paye, Monitor auteur) {
        Student eleve = students.findById(studentId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Eleve introuvable"));
        guard.requireClubAccess(eleve.getGroup().getClub().getId());
        if (!saisons().contains(saison)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "La saison " + Season.label(saison) + " n'est pas ouverte aux paiements.");
        }

        var existant = paiements.findByStudent_IdAndSeason(studentId, saison);
        if (paye && existant.isEmpty()) {
            CotisationPayee paiement = new CotisationPayee();
            paiement.setStudent(eleve);
            paiement.setSeason(saison);
            paiement.setMarkedAt(Instant.now());
            paiement.setMarkedBy(auteur);
            paiements.save(paiement);
        } else if (!paye) {
            existant.ifPresent(paiements::delete);
        }
        return eleve;
    }

    private static String texte(String valeur) {
        return valeur == null ? "" : valeur;
    }
}
