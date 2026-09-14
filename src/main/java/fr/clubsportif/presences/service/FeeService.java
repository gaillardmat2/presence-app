package fr.clubsportif.presences.service;

import fr.clubsportif.presences.domain.BeltCategory;
import fr.clubsportif.presences.domain.CashCategory;
import fr.clubsportif.presences.domain.CashDirection;
import fr.clubsportif.presences.domain.CashEntry;
import fr.clubsportif.presences.domain.Club;
import fr.clubsportif.presences.domain.FeeMatcher;
import fr.clubsportif.presences.domain.FeeRate;
import fr.clubsportif.presences.domain.Monitor;
import fr.clubsportif.presences.domain.Mutuelles;
import fr.clubsportif.presences.domain.Person;
import fr.clubsportif.presences.domain.Season;
import fr.clubsportif.presences.domain.Student;
import fr.clubsportif.presences.repository.CashEntryRepository;
import fr.clubsportif.presences.repository.ClubRepository;
import fr.clubsportif.presences.repository.FeeRateRepository;
import fr.clubsportif.presences.repository.PersonRepository;
import fr.clubsportif.presences.repository.StudentRepository;
import fr.clubsportif.presences.security.AccessGuard;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Les cotisations : ce qui est du, ce qui est verse, et par qui.
 *
 * <h2>Une cotisation est une recette du livre</h2>
 * Il n'y a pas de table de paiements. Un versement encaisse est une ligne du
 * livre, en rubrique {@code COTISATIONS}, portant en plus la personne et la
 * saison. Deux tables auraient donne deux totaux, et l'obligation de les
 * reconcilier chaque annee.
 *
 * <h2>Rien n'est rattache tout seul</h2>
 * Une ligne bancaire est lue, des propositions sont faites, et un humain
 * confirme. Rattacher de l'argent a la mauvaise personne sur une ressemblance
 * de nom fait deux erreurs d'un coup : une somme apparait ou elle n'a rien a
 * faire, et manque la ou on la cherche. Le doute reste donc visible tant que
 * personne n'a tranche.
 *
 * <h2>Saison et exercice</h2>
 * La cotisation se compte par saison sportive (septembre a aout), le livre par
 * annee civile. Un versement de septembre 2025 est une recette de l'exercice
 * 2025 et une cotisation de la saison 2025-2026. Les deux notions cohabitent
 * sans se confondre — voir {@link Season}.
 */
@Service
public class FeeService {

    private final FeeRateRepository rates;
    private final CashEntryRepository entries;
    private final StudentRepository students;
    private final PersonRepository persons;
    private final ClubRepository clubs;
    private final fr.clubsportif.presences.repository.MonitorRepository monitors;
    private final AccessGuard guard;

    public FeeService(FeeRateRepository rates,
                      CashEntryRepository entries,
                      StudentRepository students,
                      PersonRepository persons,
                      ClubRepository clubs,
                      fr.clubsportif.presences.repository.MonitorRepository monitors,
                      AccessGuard guard) {
        this.rates = rates;
        this.entries = entries;
        this.students = students;
        this.persons = persons;
        this.clubs = clubs;
        this.monitors = monitors;
        this.guard = guard;
    }

    // ---------------------------------------------------------------- bareme

    @Transactional(readOnly = true)
    public List<FeeRate> baremes(Long clubId, int saison) {
        guard.requireClubAccess(clubId);
        return rates.findByClubIdAndSeasonOrderByAmountCentsAsc(clubId, saison);
    }

    @Transactional
    public FeeRate enregistrerBareme(Club club, int saison, String libelle, long centimes,
                                     BeltCategory cursus, Monitor auteur) {
        guard.requireClubAccess(club.getId());
        if (libelle == null || libelle.isBlank()) {
            throw new IllegalArgumentException("Le tarif a besoin d'un nom");
        }
        if (centimes <= 0) {
            throw new IllegalArgumentException("Un tarif se compte en euros, au-dessus de zero");
        }
        FeeRate tarif = new FeeRate();
        tarif.setClub(club);
        tarif.setSeason(saison);
        tarif.setLabel(libelle.trim());
        tarif.setAmountCents(centimes);
        tarif.setBeltCategory(cursus);
        tarif.setCreatedBy(auteur);
        return rates.save(tarif);
    }

    @Transactional
    public void supprimerBareme(Long id) {
        FeeRate tarif = rates.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Tarif introuvable"));
        guard.requireClubAccess(tarif.getClub().getId());
        // Rien a verifier : le bareme dit ce qui est attendu, il ne porte aucun
        // versement. Le supprimer ne fait pas disparaitre un euro du livre — il
        // rend seulement le reste du incalculable, ce que l'ecran dira.
        rates.delete(tarif);
    }

    /**
     * Recopie le bareme d'une saison vers une autre.
     *
     * <p>Les tarifs bougent peu d'une annee sur l'autre. Sans cette reprise, le
     * premier geste de chaque rentree serait de resaisir quatre lignes a
     * l'identique — et l'oubli de le faire donnerait une saison ou plus personne
     * ne doit rien.</p>
     */
    @Transactional
    public int reprendreBareme(Club club, int depuis, int vers, Monitor auteur) {
        guard.requireClubAccess(club.getId());
        List<FeeRate> existants = rates.findByClubIdAndSeasonOrderByAmountCentsAsc(club.getId(), vers);
        List<String> deja = new ArrayList<>();
        for (FeeRate tarif : existants) {
            deja.add(tarif.getLabel());
        }
        int repris = 0;
        for (FeeRate source : rates.findByClubIdAndSeasonOrderByAmountCentsAsc(club.getId(), depuis)) {
            if (deja.contains(source.getLabel())) {
                continue;
            }
            FeeRate copie = new FeeRate();
            copie.setClub(club);
            copie.setSeason(vers);
            copie.setLabel(source.getLabel());
            copie.setAmountCents(source.getAmountCents());
            copie.setBeltCategory(source.getBeltCategory());
            copie.setCreatedBy(auteur);
            rates.save(copie);
            repris++;
        }
        return repris;
    }

    // ------------------------------------------------------------------ etat

    /** Ce qu'un membre doit et ce qu'il a verse, pour une saison. */
    public record Ligne(Person personne,
                        String nom,
                        String groupe,
                        FeeRate tarif,
                        long attenduCents,
                        long payeCents,
                        List<CashEntry> versements) {

        public long resteCents() {
            return Math.max(0, attenduCents - payeCents);
        }

        public boolean solde() {
            return attenduCents > 0 && payeCents >= attenduCents;
        }

        /** Verse alors que rien n'est attendu : un tarif manque au bareme. */
        public boolean sansTarif() {
            return attenduCents == 0;
        }

        public boolean commence() {
            return payeCents > 0 && !solde();
        }

        public String attenduLabel() {
            return euros(attenduCents);
        }

        public String payeLabel() {
            return euros(payeCents);
        }

        public String resteLabel() {
            return euros(resteCents());
        }

        private static String euros(long centimes) {
            return String.format("%d,%02d", centimes / 100, Math.abs(centimes % 100));
        }

        // Les gabarits lisent des getX()/isX(), pas l'accesseur canonique d'un
        // record. Sans eux la page tombe en 500 a l'affichage, et rien ne le dit
        // a la compilation. C'est la convention du reste du projet.

        public Person getPersonne() {
            return personne;
        }

        public String getNom() {
            return nom;
        }

        public String getGroupe() {
            return groupe;
        }

        public FeeRate getTarif() {
            return tarif;
        }

        public long getAttenduCents() {
            return attenduCents;
        }

        public long getPayeCents() {
            return payeCents;
        }

        public long getResteCents() {
            return resteCents();
        }

        public List<CashEntry> getVersements() {
            return versements;
        }

        public boolean isSolde() {
            return solde();
        }

        public boolean isCommence() {
            return commence();
        }

        public boolean isSansTarif() {
            return sansTarif();
        }

        public String getAttenduLabel() {
            return attenduLabel();
        }

        public String getPayeLabel() {
            return payeLabel();
        }

        public String getResteLabel() {
            return resteLabel();
        }
    }

    /** L'etat d'une saison, membre par membre, plus les totaux. */
    public record Etat(int saison,
                       List<Ligne> lignes,
                       long attenduCents,
                       long payeCents,
                       int soldes,
                       int commences,
                       int impayes,
                       int sansIdentite,
                       boolean baremeVide) {

        public long resteCents() {
            return Math.max(0, attenduCents - payeCents);
        }

        public String attenduLabel() {
            return Ligne.euros(attenduCents);
        }

        public String payeLabel() {
            return Ligne.euros(payeCents);
        }

        public String resteLabel() {
            return Ligne.euros(resteCents());
        }

        public String saisonLabel() {
            return Season.label(saison);
        }

        // Pour les gabarits : voir Ligne.

        public int getSaison() {
            return saison;
        }

        public List<Ligne> getLignes() {
            return lignes;
        }

        public long getAttenduCents() {
            return attenduCents;
        }

        public long getPayeCents() {
            return payeCents;
        }

        public long getResteCents() {
            return resteCents();
        }

        public int getSoldes() {
            return soldes;
        }

        public int getCommences() {
            return commences;
        }

        public int getImpayes() {
            return impayes;
        }

        public int getSansIdentite() {
            return sansIdentite;
        }

        public boolean isBaremeVide() {
            return baremeVide;
        }

        public String getAttenduLabel() {
            return attenduLabel();
        }

        public String getPayeLabel() {
            return payeLabel();
        }

        public String getResteLabel() {
            return resteLabel();
        }

        public String getSaisonLabel() {
            return saisonLabel();
        }
    }

    @Transactional(readOnly = true)
    public Etat etat(Long clubId, int saison) {
        guard.requireClubAccess(clubId);

        List<FeeRate> bareme = rates.findByClubIdAndSeasonOrderByAmountCentsAsc(clubId, saison);
        Map<BeltCategory, FeeRate> parCursus = new HashMap<>();
        for (FeeRate tarif : bareme) {
            if (tarif.getBeltCategory() != null) {
                parCursus.putIfAbsent(tarif.getBeltCategory(), tarif);
            }
        }

        // Les versements deja rattaches, regroupes par personne.
        Map<Long, List<CashEntry>> versements = new LinkedHashMap<>();
        for (CashEntry entry : entries.cotisationsDeLaSaison(clubId, saison)) {
            Long personId = entry.getPerson() == null ? null : entry.getPerson().getId();
            if (personId != null) {
                versements.computeIfAbsent(personId, k -> new ArrayList<>()).add(entry);
            }
        }

        List<Ligne> lignes = new ArrayList<>();
        long attenduTotal = 0;
        long payeTotal = 0;
        int soldes = 0;
        int commences = 0;
        int impayes = 0;
        int sansIdentite = 0;

        for (Student eleve : students.actifsDuClub(clubId)) {
            Person personne = eleve.getPerson();
            if (personne == null) {
                // Une fiche sans identite ne peut pas porter de cotisation : on
                // la compte pour le dire, plutot que de la faire disparaitre.
                sansIdentite++;
                continue;
            }
            FeeRate tarif = tarifDe(eleve, parCursus, bareme);
            long attendu = tarif == null ? 0 : tarif.getAmountCents();
            List<CashEntry> siens = versements.getOrDefault(personne.getId(), List.of());
            long paye = 0;
            for (CashEntry entry : siens) {
                paye += entry.getAmountCents();
            }

            Ligne ligne = new Ligne(personne,
                    eleve.getLastName() + " " + eleve.getFirstName(),
                    eleve.getGroup() == null ? null : eleve.getGroup().getName(),
                    tarif, attendu, paye, siens);
            lignes.add(ligne);

            attenduTotal += attendu;
            payeTotal += paye;
            if (ligne.solde()) {
                soldes++;
            } else if (ligne.commence()) {
                commences++;
            } else {
                impayes++;
            }
        }

        return new Etat(saison, lignes, attenduTotal, payeTotal,
                soldes, commences, impayes, sansIdentite, bareme.isEmpty());
    }

    /**
     * Le tarif qui concerne cet eleve.
     *
     * <p>Par cursus quand le bareme le precise. Sinon, et seulement s'il n'y a
     * qu'un tarif, celui-la : deviner entre plusieurs reviendrait a inventer une
     * dette. Un eleve dont le cursus n'a pas de tarif apparait « sans tarif »,
     * ce qui se voit et se corrige, au lieu d'etre compte a zero en silence.</p>
     */
    private FeeRate tarifDe(Student eleve, Map<BeltCategory, FeeRate> parCursus, List<FeeRate> bareme) {
        BeltCategory cursus = eleve.getBeltCategory();
        if (cursus != null && parCursus.containsKey(cursus)) {
            return parCursus.get(cursus);
        }
        if (bareme.size() == 1 && bareme.get(0).getBeltCategory() == null) {
            return bareme.get(0);
        }
        return null;
    }

    // ---------------------------------------------------------- propositions

    /** Une recette a classer, et les membres qu'elle pourrait concerner. */
    public record Piste(CashEntry mouvement, List<FeeMatcher.Proposition> propositions, int saison) {

        public FeeMatcher.Proposition meilleure() {
            return propositions.isEmpty() ? null : propositions.get(0);
        }

        public boolean ambigue() {
            return propositions.size() > 1;
        }

        // Pour les gabarits : voir Ligne.

        public CashEntry getMouvement() {
            return mouvement;
        }

        public List<FeeMatcher.Proposition> getPropositions() {
            return propositions;
        }

        public int getSaison() {
            return saison;
        }

        public FeeMatcher.Proposition getMeilleure() {
            return meilleure();
        }

        public boolean isAmbigue() {
            return ambigue();
        }
    }

    /**
     * Les recettes a classer ou une cotisation se cache, les plus sures d'abord.
     *
     * <p>Seules les recettes sont lues : une cotisation entre, elle ne sort pas.
     * Et seules celles qui restent a classer : une ligne deja relue a recu son
     * jugement, revenir dessus serait remettre en cause un travail fait.</p>
     */
    @Transactional(readOnly = true)
    public List<Piste> pistes(Long clubId) {
        guard.requireClubAccess(clubId);

        Club club = clubs.findById(clubId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Club introuvable"));
        List<String> mutuelles = Mutuelles.pour(club.getMutuelles());

        List<FeeMatcher.Personne> gens = new ArrayList<>();
        for (Student eleve : students.actifsDuClub(clubId)) {
            if (eleve.getPerson() != null) {
                gens.add(new FeeMatcher.Personne(eleve.getPerson().getId(),
                        eleve.getFirstName(), eleve.getLastName()));
            }
        }

        // Tous les montants du bareme, toutes saisons : un versement de
        // septembre peut porter le tarif de la saison qui commence.
        List<Long> montants = new ArrayList<>();
        for (FeeRate tarif : rates.findByClubIdOrderBySeasonDescAmountCentsAsc(clubId)) {
            montants.add(tarif.getAmountCents());
        }

        List<Piste> pistes = new ArrayList<>();
        for (CashEntry mouvement : entries.recettesAClasser(clubId)) {
            String texte = lisible(mouvement);
            boolean montantConnu = montants.contains(mouvement.getAmountCents());
            List<FeeMatcher.Proposition> propositions =
                    FeeMatcher.proposer(texte, gens, mutuelles, montantConnu);
            if (!propositions.isEmpty()) {
                pistes.add(new Piste(mouvement, propositions, Season.of(mouvement.getEntryDate())));
            }
        }

        pistes.sort((a, b) -> {
            int force = Integer.compare(
                    b.meilleure().indices().force(), a.meilleure().indices().force());
            return force != 0 ? force : b.mouvement().getEntryDate().compareTo(a.mouvement().getEntryDate());
        });
        return pistes;
    }

    /**
     * Tout ce qu'une ligne porte comme texte lisible.
     *
     * <p>Le nom peut etre dans le libelle, dans la communication reprise en
     * note, ou dans le nom de contrepartie — selon la banque et selon que le
     * virement vient du membre ou de sa mutualite. On les lit tous les trois
     * plutot que de parier sur l'un.</p>
     */
    private String lisible(CashEntry mouvement) {
        StringBuilder texte = new StringBuilder();
        if (mouvement.getLabel() != null) {
            texte.append(mouvement.getLabel()).append(' ');
        }
        if (mouvement.getCounterpartyName() != null) {
            texte.append(mouvement.getCounterpartyName()).append(' ');
        }
        if (mouvement.getNotes() != null) {
            texte.append(mouvement.getNotes());
        }
        return texte.toString();
    }

    // ------------------------------------------------------------ confirmer

    /**
     * Confirme qu'une ligne du livre est la cotisation de cette personne.
     *
     * <p>Trois choses d'un coup, parce qu'elles sont la meme : la rubrique passe
     * en cotisations, la personne et la saison sont inscrites, et le drapeau
     * « a classer » retombe — un humain vient de juger.</p>
     */
    @Transactional
    public CashEntry rattacher(Long entryId, Long personId, Integer saison, Monitor auteur) {
        CashEntry mouvement = entries.findById(entryId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Mouvement introuvable"));
        guard.requireClubAccess(mouvement.getClub().getId());

        if (mouvement.getDirection() != CashDirection.RECETTE) {
            throw new IllegalArgumentException("Une cotisation est une recette, pas une dépense");
        }
        Person personne = persons.findById(personId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Personne introuvable"));
        exigePersonneDuClub(personne, mouvement.getClub().getId());

        mouvement.setCategory(CashCategory.COTISATIONS);
        mouvement.setPerson(personne);
        mouvement.setFeeSeason(saison == null
                ? Season.of(mouvement.getEntryDate())
                : Season.parse(saison));
        mouvement.setToClassify(false);
        if (auteur != null && mouvement.getCreatedBy() == null) {
            mouvement.setCreatedBy(auteur);
        }
        return entries.save(mouvement);
    }

    /**
     * Cette personne releve-t-elle bien de ce club ?
     *
     * <h2>Pourquoi cette verification manquait, et ce qu'elle laissait passer</h2>
     * Le controle portait sur le <strong>mouvement</strong> — celui-la est bien
     * dans mon club — et l'action portait sur la <strong>personne</strong>, dont
     * l'identifiant arrivait du formulaire sans etre verifie. Or une
     * {@code Person} existe pour chaque eleve de l'organisation : l'espace des
     * identifiants, c'est l'annuaire complet des mineurs, tous clubs confondus.
     *
     * <p>Un gerant pouvait donc poster {@code personne=1}, {@code 2}, {@code 3}
     * et lire en retour, dans le message de confirmation, le prenom et le nom de
     * chaque eleve des autres clubs. Pire pour l'inscription manuelle : le nom
     * partait s'ecrire dans le libelle du livre de son propre club, ou il
     * restait lisible et exportable.</p>
     *
     * <p>La regle est celle que {@code PersonService.exigeUnClubCommun} applique
     * deja au rattachement d'identite : on ne nomme que les gens de chez soi.</p>
     */
    private void exigePersonneDuClub(Person personne, Long clubId) {
        for (Student fiche : students.findByPerson_Id(personne.getId())) {
            if (fiche.getGroup() != null && fiche.getGroup().getClub() != null
                    && clubId.equals(fiche.getGroup().getClub().getId())) {
                return;
            }
        }
        // Un moniteur du club peut aussi payer une cotisation : il suit les
        // cours qu'il encadre.
        for (fr.clubsportif.presences.domain.Monitor compte : monitors.findByPerson_Id(personne.getId())) {
            if (compte.belongsTo(clubId)) {
                return;
            }
        }
        // Le message ne nomme personne : refuser en citant le nom rendrait le
        // refus aussi bavard que l'acces qu'il interdit.
        throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                "Cette personne ne releve pas de ce club");
    }

    /** Detache une ligne : elle redevient une recette a classer. */
    @Transactional
    public void detacher(Long entryId) {
        CashEntry mouvement = entries.findById(entryId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Mouvement introuvable"));
        guard.requireClubAccess(mouvement.getClub().getId());
        mouvement.setPerson(null);
        mouvement.setFeeSeason(null);
        entries.save(mouvement);
    }

    /**
     * Inscrit a la main une cotisation qui n'est pas passee par la banque —
     * l'espece remise un dimanche matin.
     */
    @Transactional
    public CashEntry inscrire(Club club, Long personId, int saison, long centimes,
                              LocalDate quand, String libelle,
                              fr.clubsportif.presences.domain.PaymentMethod moyen, Monitor auteur) {
        guard.requireClubAccess(club.getId());
        if (centimes <= 0) {
            throw new IllegalArgumentException("Un versement se compte en euros, au-dessus de zéro");
        }
        Person personne = persons.findById(personId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Personne introuvable"));
        exigePersonneDuClub(personne, club.getId());

        CashEntry mouvement = new CashEntry();
        mouvement.setClub(club);
        mouvement.setDirection(CashDirection.RECETTE);
        mouvement.setCategory(CashCategory.COTISATIONS);
        mouvement.setEntryDate(quand == null ? LocalDate.now() : quand);
        mouvement.setAmountCents(centimes);
        mouvement.setPaymentMethod(moyen == null
                ? fr.clubsportif.presences.domain.PaymentMethod.CAISSE : moyen);
        mouvement.setPerson(personne);
        mouvement.setFeeSeason(Season.parse(saison));
        mouvement.setLabel(libelle == null || libelle.isBlank()
                ? "Cotisation " + Season.label(Season.parse(saison)) + " — "
                        + personne.getFirstName() + " " + personne.getLastName()
                : libelle.trim());
        mouvement.setCreatedBy(auteur);
        return entries.save(mouvement);
    }
}
