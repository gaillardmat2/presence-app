package fr.clubsportif.presences.service;

import fr.clubsportif.presences.domain.Club;
import fr.clubsportif.presences.domain.CotisationPayee;
import fr.clubsportif.presences.domain.Monitor;
import fr.clubsportif.presences.domain.Person;
import fr.clubsportif.presences.domain.Season;
import fr.clubsportif.presences.domain.Student;
import fr.clubsportif.presences.repository.ClubRepository;
import fr.clubsportif.presences.repository.CotisationPayeeRepository;
import fr.clubsportif.presences.repository.MonitorRepository;
import fr.clubsportif.presences.repository.PersonRepository;
import fr.clubsportif.presences.repository.StudentRepository;
import fr.clubsportif.presences.security.AccessGuard;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.text.Normalizer;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Qui a paye sa cotisation, saison par saison : un oui ou un non.
 *
 * <h2>Pourquoi si simple</h2>
 * Le club a demande un oui ou un non coche a la main, et le retrait de l'ecran
 * qui deduisait le « paye » des versements du livre. Pas de montant, pas de
 * rapprochement bancaire : une ligne dans {@code cotisation_payee} dit « paye »,
 * son absence dit « non ».
 *
 * <h2>Tout le monde paie</h2>
 * Eleve, moniteur, administrateur : une personne du club doit une cotisation,
 * qu'elle ait un groupe ou non. La meme personne n'apparait qu'une fois. Il
 * n'y a pas de fiche professeur a part — qui encadre est un moniteur.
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

    /** Une ligne de l'ecran : un membre du club et son paiement, s'il existe. */
    public record Ligne(MembreService.Fiche membre, CotisationPayee paiement) {

        public boolean isPaye() {
            return paiement != null;
        }

        public String getNom() {
            return membre.getNom();
        }

        public String getRoles() {
            return membre.getRoles();
        }

        public String getGroupe() {
            return membre.getGroupe();
        }

        public boolean isActif() {
            return membre.isActif();
        }

        public String getStatut() {
            return membre.getStatut();
        }

        public String getCible() {
            return membre.getCible();
        }

        public Long getCibleId() {
            return membre.getCibleId();
        }

        public Long getStudentId() {
            return membre.getStudentId();
        }

        public Long getMonitorId() {
            return membre.getMonitorId();
        }

        /** « le 12/06/2026 par Marie Dupont », ou rien. */
        public String getDetail() {
            return detail(paiement);
        }
    }

    /** Nom, club et fiche eleve eventuelle, pour la redirection apres un clic. */
    public record Marque(String nom, Long clubId, Long studentId) {}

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
    private final MonitorRepository monitors;
    private final PersonRepository persons;
    private final ClubRepository clubs;
    private final PersonService personService;
    private final MembreService membres;
    private final AccessGuard guard;

    public CotisationService(CotisationPayeeRepository paiements,
                             StudentRepository students,
                             MonitorRepository monitors,
                             PersonRepository persons,
                             ClubRepository clubs,
                             PersonService personService,
                             MembreService membres,
                             AccessGuard guard) {
        this.paiements = paiements;
        this.students = students;
        this.monitors = monitors;
        this.persons = persons;
        this.clubs = clubs;
        this.personService = personService;
        this.membres = membres;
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
     * Les membres d'un club pour une saison.
     *
     * <p>Ceux qui sont en activite — eleve actif, ou moniteur dont le compte
     * est ouvert — plus ceux qui ont paye cette saison-la et sont partis
     * depuis : sans eux, une saison passee se lirait comme si personne n'avait
     * jamais paye. Quelqu'un sans groupe reste visible tant qu'aucun groupe
     * n'est choisi.</p>
     */
    @Transactional(readOnly = true)
    public Etat etat(Long clubId, int saison, Long groupId, Filtre filtre) {
        guard.requireClubAccess(clubId);

        Map<Long, CotisationPayee> parPersonne = new HashMap<>();
        Map<Long, CotisationPayee> parEleve = new HashMap<>();
        List<CotisationPayee> saisonClub = paiements.deLaSaison(clubId, saison);
        for (CotisationPayee paiement : saisonClub) {
            if (paiement.getPerson() != null) {
                parPersonne.putIfAbsent(paiement.getPerson().getId(), paiement);
            }
            if (paiement.getStudent() != null) {
                parEleve.putIfAbsent(paiement.getStudent().getId(), paiement);
            }
        }

        List<MembreService.Fiche> population = new ArrayList<>();
        Set<Long> personnesVues = new HashSet<>();
        Set<Long> elevesVus = new HashSet<>();
        for (MembreService.Fiche fiche : membres.duClub(clubId, null)) {
            CotisationPayee paiement = paiementDe(fiche, parPersonne, parEleve);
            if (!fiche.isActif() && paiement == null) {
                continue;
            }
            population.add(fiche);
            if (fiche.personId() != null) {
                personnesVues.add(fiche.personId());
            }
            if (fiche.studentId() != null) {
                elevesVus.add(fiche.studentId());
            }
        }
        for (CotisationPayee paiement : saisonClub) {
            boolean connu = (paiement.getPerson() != null
                    && personnesVues.contains(paiement.getPerson().getId()))
                    || (paiement.getStudent() != null
                    && elevesVus.contains(paiement.getStudent().getId()));
            if (connu || (paiement.getPerson() == null && paiement.getStudent() == null)) {
                continue;
            }
            MembreService.Fiche partie = membres.parti(paiement.getPerson(), paiement.getStudent());
            population.add(partie);
            if (partie.personId() != null) {
                personnesVues.add(partie.personId());
            }
            if (partie.studentId() != null) {
                elevesVus.add(partie.studentId());
            }
        }

        List<Ligne> toutes = new ArrayList<>();
        for (MembreService.Fiche fiche : population) {
            if (!fiche.concerne(groupId)) {
                continue;
            }
            toutes.add(new Ligne(fiche, paiementDe(fiche, parPersonne, parEleve)));
        }
        toutes.sort(Comparator
                .comparing((Ligne l) -> texte(l.membre().nomFamille()), String.CASE_INSENSITIVE_ORDER)
                .thenComparing(l -> texte(l.membre().prenom()), String.CASE_INSENSITIVE_ORDER));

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

    /**
     * Le meme etat que l'ecran, en classeur. Pas de montant : une cotisation
     * est un oui ou un non, et le fichier ne doit pas en inventer un.
     */
    public static byte[] classeur(Etat etat, int saison) {
        String libelle = Season.label(saison);
        XlsxWriter classeur = new XlsxWriter();
        XlsxWriter.Feuille feuille = classeur.feuille("Cotisations")
                .impression(XlsxWriter.Impression.a4Portrait())
                .largeurs(22, 18, 28, 24, 14, 16);
        feuille.entete("Nom", "Prénom", "Rôle", "Groupe", "Saison", "Statut");
        for (Ligne ligne : etat.lignes()) {
            MembreService.Fiche fiche = ligne.membre();
            feuille.ligne(
                    XlsxWriter.Cell.texte(fiche.nomFamille()),
                    XlsxWriter.Cell.texte(fiche.prenom()),
                    XlsxWriter.Cell.texte(ligne.getRoles()),
                    XlsxWriter.Cell.texte(ligne.getGroupe()),
                    XlsxWriter.Cell.texte(libelle),
                    XlsxWriter.Cell.texte(ligne.isPaye() ? "Payé" : "Non payé"));
        }
        return classeur.enOctets();
    }

    /** {@code cotisations-dojo-adultes-2025-2026-non-payes.xlsx}. */
    public static String nomDeFichier(String club, String groupe, int saison, Filtre filtre) {
        StringBuilder nom = new StringBuilder("cotisations-").append(slug(club));
        if (groupe != null && !groupe.isBlank()) {
            nom.append('-').append(slug(groupe));
        }
        nom.append('-').append(Season.label(saison));
        if (filtre != null && filtre != Filtre.TOUS) {
            nom.append('-').append(filtre.getCle());
        }
        return nom.append(".xlsx").toString();
    }

    private static String slug(String valeur) {
        String base = Normalizer.normalize(valeur == null ? "" : valeur, Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "")
                .replaceAll("[^A-Za-z0-9]+", "-")
                .replaceAll("(^-|-$)", "")
                .toLowerCase();
        return base.isBlank() ? "club" : base;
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
        if (eleve.getPerson() != null) {
            Long clubId = eleve.getGroup().getClub().getId();
            for (CotisationPayee paiement : paiements.findByPerson_IdAndClub_Id(
                    eleve.getPerson().getId(), clubId)) {
                parSaison.putIfAbsent(paiement.getSeason(), paiement);
            }
        }
        List<Statut> statuts = new ArrayList<>();
        for (int saison : saisons) {
            CotisationPayee paiement = parSaison.get(saison);
            statuts.add(new Statut(saison, paiement != null, detail(paiement)));
        }
        return statuts;
    }

    // --------------------------------------------------------------- marquer

    /**
     * Coche ou decoche depuis la fiche eleve. Idempotent : cocher quelqu'un
     * deja marque ne change ni la date ni l'auteur, qui disent quand le
     * paiement a ete constate.
     */
    @Transactional
    public Marque marquer(Long studentId, int saison, boolean paye, Monitor auteur) {
        Student eleve = students.findById(studentId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Eleve introuvable"));
        Long clubId = eleve.getGroup().getClub().getId();
        guard.requireClubAccess(clubId);
        exigerSaison(saison);

        var existant = paiements.findByStudent_IdAndSeason(studentId, saison);
        if (existant.isEmpty() && eleve.getPerson() != null) {
            existant = premier(paiements.deLaPersonne(eleve.getPerson().getId(), clubId, saison));
        }
        if (paye && existant.isEmpty()) {
            enregistrer(eleve.getPerson(), eleve, eleve.getGroup().getClub(), saison, auteur);
        } else if (paye) {
            relier(existant.get(), eleve.getPerson(), eleve, eleve.getGroup().getClub());
        } else {
            existant.ifPresent(paiements::delete);
        }
        return new Marque(eleve.getFullName(), clubId, eleve.getId());
    }

    /** Coche ou decoche un moniteur qui n'a pas forcement de fiche eleve. */
    @Transactional
    public Marque marquerMoniteur(Long monitorId, Long clubId, int saison, boolean paye, Monitor auteur) {
        if (clubId == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Club manquant");
        }
        guard.requireClubAccess(clubId);
        exigerSaison(saison);
        Monitor moniteur = monitors.findById(monitorId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Moniteur introuvable"));
        boolean dansLeClub = !moniteur.isArchive() && moniteur.membershipIn(clubId) != null;
        if (!dansLeClub) {
            Person deja = moniteur.getPerson();
            boolean aPaye = deja != null && !paiements.deLaPersonne(deja.getId(), clubId, saison).isEmpty();
            if (!aPaye) {
                throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Moniteur introuvable");
            }
        }
        Person person = personService.ensureFor(moniteur);
        // ensureFor rattache la personne en memoire ; la requete suivante lit
        // la base. Sans ecriture, un moniteur qui n'avait pas encore de
        // personne serait introuvable a la ligne d'apres.
        monitors.saveAndFlush(moniteur);
        return marquerPersonne(person.getId(), clubId, saison, paye, auteur);
    }

    /** Coche ou decoche une personne du club, eleve ou moniteur. */
    @Transactional
    public Marque marquerPersonne(Long personId, Long clubId, int saison, boolean paye, Monitor auteur) {
        if (clubId == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Club manquant");
        }
        guard.requireClubAccess(clubId);
        exigerSaison(saison);
        Person person = persons.findById(personId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Personne introuvable"));
        Club club = clubs.findById(clubId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Club introuvable"));

        List<CotisationPayee> existants = new ArrayList<>(paiements.deLaPersonne(personId, clubId, saison));
        Student eleve = eleveDuClub(personId, clubId);
        if (eleve != null) {
            paiements.findByStudent_IdAndSeason(eleve.getId(), saison).ifPresent(ligne -> {
                if (existants.stream().noneMatch(e -> e.getId().equals(ligne.getId()))) {
                    existants.add(ligne);
                }
            });
        }
        if (!estMembre(personId, clubId) && existants.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Personne introuvable");
        }

        if (paye && existants.isEmpty()) {
            enregistrer(person, eleve, club, saison, auteur);
        } else if (paye) {
            relier(existants.get(0), person, eleve, club);
        } else {
            existants.forEach(paiements::delete);
        }
        return new Marque(person.getFullName(), clubId, eleve == null ? null : eleve.getId());
    }

    private void exigerSaison(int saison) {
        if (!saisons().contains(saison)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "La saison " + Season.label(saison) + " n'est pas ouverte aux paiements.");
        }
    }

    private void enregistrer(Person person, Student eleve, Club club, int saison, Monitor auteur) {
        CotisationPayee paiement = new CotisationPayee();
        paiement.setPerson(person);
        paiement.setStudent(eleve);
        paiement.setClub(club);
        paiement.setSeason(saison);
        paiement.setMarkedAt(Instant.now());
        paiement.setMarkedBy(auteur);
        paiements.save(paiement);
    }

    /** Complete les liens manquants sans toucher a la date ni a l'auteur. */
    private void relier(CotisationPayee paiement, Person person, Student eleve, Club club) {
        boolean change = false;
        if (paiement.getPerson() == null && person != null) {
            paiement.setPerson(person);
            change = true;
        }
        if (paiement.getStudent() == null && eleve != null) {
            paiement.setStudent(eleve);
            change = true;
        }
        if (paiement.getClub() == null && club != null) {
            paiement.setClub(club);
            change = true;
        }
        if (change) {
            paiements.save(paiement);
        }
    }

    private boolean estMembre(Long personId, Long clubId) {
        for (Student eleve : students.findByPerson_Id(personId)) {
            if (eleve.getGroup() != null && clubId.equals(eleve.getGroup().getClub().getId())) {
                return true;
            }
        }
        for (Monitor moniteur : monitors.findByPerson_Id(personId)) {
            if (!moniteur.isArchive() && moniteur.membershipIn(clubId) != null) {
                return true;
            }
        }
        return false;
    }

    private Student eleveDuClub(Long personId, Long clubId) {
        Student secours = null;
        for (Student eleve : students.findByPerson_Id(personId)) {
            if (eleve.getGroup() == null || !clubId.equals(eleve.getGroup().getClub().getId())) {
                continue;
            }
            if (eleve.isActive()) {
                return eleve;
            }
            if (secours == null) {
                secours = eleve;
            }
        }
        return secours;
    }

    private static java.util.Optional<CotisationPayee> premier(List<CotisationPayee> lignes) {
        return lignes.isEmpty() ? java.util.Optional.empty() : java.util.Optional.of(lignes.get(0));
    }

    private static CotisationPayee paiementDe(MembreService.Fiche fiche,
                                              Map<Long, CotisationPayee> parPersonne,
                                              Map<Long, CotisationPayee> parEleve) {
        if (fiche.personId() != null) {
            CotisationPayee paiement = parPersonne.get(fiche.personId());
            if (paiement != null) {
                return paiement;
            }
        }
        return fiche.studentId() == null ? null : parEleve.get(fiche.studentId());
    }

    private static String detail(CotisationPayee paiement) {
        if (paiement == null) {
            return "";
        }
        String quand = "le " + JOUR.format(paiement.getMarkedAt());
        Monitor qui = paiement.getMarkedBy();
        return qui == null ? quand : quand + " par " + qui.getFullName();
    }

    private static String texte(String valeur) {
        return valeur == null ? "" : valeur;
    }
}
