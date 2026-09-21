package fr.clubsportif.presences.service;

import fr.clubsportif.presences.domain.CashCategory;
import fr.clubsportif.presences.domain.CashDirection;
import fr.clubsportif.presences.domain.CashEntry;
import fr.clubsportif.presences.domain.Club;
import fr.clubsportif.presences.domain.Monitor;
import fr.clubsportif.presences.domain.PaymentMethod;
import fr.clubsportif.presences.repository.CashEntryRepository;
import fr.clubsportif.presences.security.AccessGuard;
import fr.clubsportif.presences.web.form.CashEntryForm;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Le livre des recettes et depenses.
 *
 * <h2>Ce que la loi demande, et rien de plus</h2>
 * Une petite ASBL belge tient une comptabilite simplifiee : un livre des
 * recettes et depenses selon le modele legal, et un etat du patrimoine. Le livre
 * est ici. Il n'a ni compte ni contrepartie : chaque ligne est une entree ou une
 * sortie d'argent, datee, classee dans une rubrique imposee, justifiee par une
 * piece.
 *
 * <h2>L'exercice est l'annee civile</h2>
 * C'est le cas de la quasi-totalite des clubs, et l'etat annuel se depose sur
 * cette base. Un exercice decale se traitera le jour ou un club en aura un — pas
 * avant, sous peine de compliquer chaque ecran pour un cas qui n'existe pas.
 *
 * <h2>Les droits se lisent par club</h2>
 * Chaque appel passe par {@link AccessGuard#requireClubAccess}. Un livre est le
 * genre de donnee qu'on ne montre pas au club d'a cote, et l'oubli d'un seul
 * controle suffirait.
 */
@Service
public class CashBookService {

    private final CashEntryRepository repository;
    private final ClubService clubService;
    private final AccessGuard guard;
    private final PlanComptableService planComptable;

    public CashBookService(CashEntryRepository repository,
                           ClubService clubService,
                           AccessGuard guard,
                           PlanComptableService planComptable) {
        this.repository = repository;
        this.clubService = clubService;
        this.guard = guard;
        this.planComptable = planComptable;
    }

    // -------------------------------------------------------------- lecture

    /** Le livre d'un exercice, dans l'ordre de lecture. */
    @Transactional(readOnly = true)
    public List<CashEntry> livre(Long clubId, int annee) {
        guard.requireClubAccess(clubId);
        return repository.ofPeriod(clubId, LocalDate.of(annee, 1, 1), LocalDate.of(annee, 12, 31));
    }

    /**
     * Le dernier exercice qui porte des mouvements, ou 0 si le livre est vide.
     *
     * <p>La banque avait deja cette regle : ouvrir sur un exercice vide alors
     * que le precedent en porte est une impasse silencieuse. Le livre et le
     * tableau de bord la partagent desormais, sans quoi les deux ecrans du meme
     * module montrent deux annees differentes.</p>
     */
    @Transactional(readOnly = true)
    public int dernierExercice(Long clubId) {
        guard.requireClubAccess(clubId);
        LocalDate derniere = repository.derniereDate(clubId);
        return derniere == null ? 0 : derniere.getYear();
    }

    @Transactional(readOnly = true)
    public CashEntry require(Long id) {
        CashEntry entry = repository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Mouvement introuvable"));
        guard.requireClubAccess(entry.getClub().getId());
        return entry;
    }

    /**
     * Le total par rubrique, dans l'ordre du modele legal, rubriques vides
     * comprises.
     *
     * <p>Les rubriques a zero sont gardees : l'etat annuel les reprend toutes,
     * et une ligne absente se lit comme un oubli plutot que comme un zero.</p>
     */
    public List<Ligne> parRubrique(List<CashEntry> entries, CashDirection sens) {
        Map<CashCategory, Long> totaux = new LinkedHashMap<>();
        for (CashCategory rubrique : CashCategory.of(sens)) {
            totaux.put(rubrique, 0L);
        }
        for (CashEntry entry : entries) {
            if (entry.getDirection() == sens && entry.getCategory() != null) {
                totaux.merge(entry.getCategory(), entry.getAmountCents(), Long::sum);
            }
        }
        List<Ligne> lignes = new ArrayList<>();
        for (Map.Entry<CashCategory, Long> ligne : totaux.entrySet()) {
            lignes.add(new Ligne(ligne.getKey().getLabel(), ligne.getValue()));
        }
        return lignes;
    }

    /**
     * L'etat legal, rubrique par rubrique, <strong>avec le plan comptable dessous</strong>.
     *
     * <h2>Pourquoi les deux niveaux, et pas l'un ou l'autre</h2>
     * Les huit rubriques du modele belge sont ce que le greffe attend, et elles
     * sont trop larges pour renseigner qui que ce soit : « Autres depenses :
     * 12 480,00 » est exact et ne dit rien. Le plan comptable du club, lui, est
     * lisible et ne suit aucun modele legal. Les mettre l'un sous l'autre donne
     * une feuille qui sert aux deux lectures.
     *
     * <h2>Le plan fixe l'ordre, pas ce qui s'affiche</h2>
     * <p>Les lignes du plan de la rubrique sont parcourues dans l'ordre du plan,
     * mais une ligne restee a zero sur l'exercice <strong>ne s'affiche
     * pas</strong> — ni ici, ni dans le classeur qui reprend la meme methode.
     * Une premiere version les ecrivait toutes, y compris a zero, pour que
     * « une ligne absente se lise comme un oubli plutot que comme un zero » ;
     * le club a demande l'inverse, une feuille qui ne montre que ce qui a
     * effectivement bouge cette annee-la, plutot que le plan comptable entier
     * a chaque tirage.</p>
     *
     * <h2>Ce qui ne figure pas au plan figure quand meme</h2>
     * Un mouvement dont le libelle n'est dans aucune ligne du plan est ajoute a
     * la suite, apres les lignes du plan. Le faire disparaitre pour respecter
     * une nomenclature ferait un total de rubrique que la somme de ses lignes
     * ne retrouve pas — exactement le genre d'ecart qu'on ne s'explique plus
     * six mois apres.
     *
     * <h2>Ce qui fait une sous-ligne</h2>
     * La <em>ligne du plan comptable</em> enregistree sur le mouvement quand il
     * en porte une, le libelle sinon. C'est ce qui permet a « Affiliation
     * FFFKAMA » de rester une seule ligne meme quand le libelle a ete precise
     * au fil des versements.
     */
    public List<Rubrique> parRubriqueDetaillee(List<CashEntry> entries, CashDirection sens) {
        Map<CashCategory, Long> totaux = new LinkedHashMap<>();
        // Les lignes du plan, semees a zero et dans l'ordre du plan.
        Map<CashCategory, Map<String, Long>> duPlan = new LinkedHashMap<>();
        Map<CashCategory, Map<String, String>> orthographe = new LinkedHashMap<>();
        // Ce qui n'est dans aucune ligne du plan, ajoute a la suite.
        Map<CashCategory, Map<String, Long>> horsPlan = new LinkedHashMap<>();
        Map<CashCategory, Map<String, String>> orthographeHorsPlan = new LinkedHashMap<>();

        for (CashCategory rubrique : CashCategory.of(sens)) {
            totaux.put(rubrique, 0L);
            Map<String, Long> lignes = new LinkedHashMap<>();
            Map<String, String> noms = new LinkedHashMap<>();
            for (String ligne : planComptable.pour(rubrique)) {
                String cle = ligne.toLowerCase(java.util.Locale.ROOT);
                lignes.put(cle, 0L);
                noms.put(cle, ligne);
            }
            duPlan.put(rubrique, lignes);
            orthographe.put(rubrique, noms);
            horsPlan.put(rubrique, new LinkedHashMap<>());
            orthographeHorsPlan.put(rubrique, new LinkedHashMap<>());
        }

        for (CashEntry entry : entries) {
            if (entry.getDirection() != sens || entry.getCategory() == null) {
                continue;
            }
            CashCategory rubrique = entry.getCategory();
            totaux.merge(rubrique, entry.getAmountCents(), Long::sum);

            String nom = sousLigne(entry);
            String cle = nom.toLowerCase(java.util.Locale.ROOT);

            Map<String, Long> lignes = duPlan.computeIfAbsent(rubrique, k -> new LinkedHashMap<>());
            if (lignes.containsKey(cle)) {
                lignes.merge(cle, entry.getAmountCents(), Long::sum);
            } else {
                horsPlan.computeIfAbsent(rubrique, k -> new LinkedHashMap<>())
                        .merge(cle, entry.getAmountCents(), Long::sum);
                orthographeHorsPlan.computeIfAbsent(rubrique, k -> new LinkedHashMap<>())
                        .putIfAbsent(cle, nom);
            }
        }

        List<Rubrique> resultat = new ArrayList<>();
        for (Map.Entry<CashCategory, Long> rubrique : totaux.entrySet()) {
            CashCategory categorie = rubrique.getKey();
            List<Ligne> details = new ArrayList<>();

            // L'ordre du plan, tel qu'il est ecrit dans PlanComptable : c'est
            // celui du dossier du club, et le trier alphabetiquement le
            // rendrait etranger a ceux qui le lisent depuis des annees. Une
            // ligne restee a zero cette annee-la ne s'affiche pas : le club a
            // demande une feuille qui ne montre que ce qui a bouge, plutot que
            // le plan comptable complet.
            Map<String, String> noms = orthographe.getOrDefault(categorie, Map.of());
            for (Map.Entry<String, Long> ligne : duPlan.getOrDefault(categorie, Map.of()).entrySet()) {
                if (ligne.getValue() != 0L) {
                    details.add(new Ligne(noms.get(ligne.getKey()), ligne.getValue()));
                }
            }

            List<Ligne> autres = new ArrayList<>();
            Map<String, String> nomsHors = orthographeHorsPlan.getOrDefault(categorie, Map.of());
            for (Map.Entry<String, Long> ligne : horsPlan.getOrDefault(categorie, Map.of()).entrySet()) {
                if (ligne.getValue() != 0L) {
                    autres.add(new Ligne(nomsHors.get(ligne.getKey()), ligne.getValue()));
                }
            }
            autres.sort(java.util.Comparator.comparing(Ligne::libelle, String.CASE_INSENSITIVE_ORDER));

            int lignesDuPlan = details.size();
            details.addAll(autres);
            resultat.add(new Rubrique(categorie.getLabel(), rubrique.getValue(), details, lignesDuPlan));
        }
        return resultat;
    }

    /** La ligne du plan si elle est renseignee, le libelle sinon. */
    private String sousLigne(CashEntry entry) {
        String plan = entry.getPlanLine();
        if (plan != null && !plan.isBlank()) {
            return plan.trim();
        }
        String libelle = entry.getLabel();
        return libelle == null || libelle.isBlank() ? "Sans libellé" : libelle.trim();
    }

    /**
     * Le total par <strong>libelle</strong>, dans l'ordre alphabetique.
     *
     * <h2>Pourquoi une seconde facon de totaliser</h2>
     * {@link #parRubrique} rend l'etat legal : huit rubriques imposees, celles
     * que le greffe attend. C'est necessaire et ce n'est pas lisible — « Autres
     * recettes : 12 480,00 » ne dit a personne d'ou vient l'argent.
     *
     * <p>Le club, lui, tient ses comptes par libelle depuis toujours :
     * Ceinture, Coaching handball, Souper club, T-SHIRT, FFFKAMA, Volontariat.
     * C'est cette feuille-la qu'on presente a l'assemblee, et c'est elle que
     * les membres relisent. Les deux vues lisent le meme livre et tombent sur
     * le meme total : ce n'est pas une seconde comptabilite, c'est le meme
     * argent regroupe autrement.</p>
     *
     * <p>Le regroupement ignore la casse et les espaces de bord — « T-shirt »
     * et « T-SHIRT » sont la meme ligne. L'orthographe retenue est celle vue
     * en premier : corriger d'autorite la casse de quelqu'un serait une
     * surprise pour rien.</p>
     */
    public List<Ligne> parLibelle(List<CashEntry> entries, CashDirection sens) {
        Map<String, Long> totaux = new LinkedHashMap<>();
        Map<String, String> orthographe = new LinkedHashMap<>();

        for (CashEntry entry : entries) {
            if (entry.getDirection() != sens) {
                continue;
            }
            String libelle = entry.getLabel() == null ? "" : entry.getLabel().trim();
            if (libelle.isEmpty()) {
                libelle = "Sans libellé";
            }
            String cle = libelle.toLowerCase(java.util.Locale.ROOT);
            orthographe.putIfAbsent(cle, libelle);
            totaux.merge(cle, entry.getAmountCents(), Long::sum);
        }

        List<Ligne> lignes = new ArrayList<>();
        for (Map.Entry<String, Long> ligne : totaux.entrySet()) {
            lignes.add(new Ligne(orthographe.get(ligne.getKey()), ligne.getValue()));
        }
        lignes.sort(java.util.Comparator.comparing(Ligne::libelle, String.CASE_INSENSITIVE_ORDER));
        return lignes;
    }

    /** Les totaux d'un exercice : ce qui est entre, ce qui est sorti, ce qui reste. */
    public Totaux totaux(List<CashEntry> entries) {
        long recettes = 0;
        long depenses = 0;
        long banque = 0;
        long caisse = 0;
        for (CashEntry entry : entries) {
            if (entry.getDirection() == CashDirection.RECETTE) {
                recettes += entry.getAmountCents();
            } else {
                depenses += entry.getAmountCents();
            }
            if (entry.getPaymentMethod() == PaymentMethod.CAISSE) {
                caisse += entry.getSignedCents();
            } else {
                banque += entry.getSignedCents();
            }
        }
        return new Totaux(recettes, depenses, banque, caisse);
    }

    // -------------------------------------------------------------- ecriture

    /**
     * Inscrit ou corrige un mouvement.
     *
     * <p>Le club d'un mouvement deja inscrit ne change pas : deplacer une ligne
     * d'un livre a l'autre reviendrait a la faire disparaitre d'un exercice
     * clos.</p>
     */
    @Transactional
    public CashEntry enregistrer(CashEntryForm form, Monitor auteur) {
        long centimes = form.centimes();
        if (centimes < 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Montant invalide");
        }
        CashCategory rubrique = CashCategory.parse(form.getCategory());
        if (rubrique == null || rubrique.getDirection() != form.getDirection()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "La rubrique ne correspond pas au sens du mouvement");
        }

        CashEntry entry;
        if (form.getId() == null) {
            guard.requireClubAccess(form.getClubId());
            Club club = clubService.requireClub(form.getClubId());
            entry = new CashEntry();
            entry.setClub(club);
            entry.setCreatedAt(Instant.now());
            entry.setCreatedBy(auteur);
        } else {
            entry = require(form.getId());
        }

        entry.setDirection(form.getDirection());
        entry.setCategory(rubrique);

        // Le rattachement a un membre ne survit pas au changement de rubrique :
        // une ligne qui n'est plus une cotisation n'est plus due par personne,
        // et la laisser rattachee ferait un versement fantome sur sa fiche.
        if (rubrique != CashCategory.COTISATIONS) {
            entry.setPerson(null);
            entry.setFeeSeason(null);
        }
        entry.setEntryDate(form.getEntryDate());
        entry.setLabel(form.getLabel().trim());
        entry.setAmountCents(centimes);
        entry.setPaymentMethod(methode(form.getPaymentMethod()));
        entry.setDocumentRef(vide(form.getDocumentRef()));
        entry.setPlanLine(vide(form.getPlanLine()));
        entry.setNotes(vide(form.getNotes()));
        entry.setStructuredReference(vide(form.getStructuredReference()));
        entry.setCounterpartyIban(vide(form.getCounterpartyIban()));
        entry.setCounterpartyName(vide(form.getCounterpartyName()));

        // Enregistrer la fiche, c'est avoir lu la rubrique proposee et l'avoir
        // gardee ou changee. Le drapeau « a classer » n'a plus lieu d'etre.
        entry.setToClassify(false);
        return repository.save(entry);
    }

    /**
     * Cree un mouvement de livre a partir d'une ligne d'extrait bancaire.
     *
     * <h2>Ce que la banque sait, et ce qu'elle ignore</h2>
     * Elle donne la date, le sens, le montant, la contrepartie et la
     * communication : tout cela est repris tel quel. Elle ignore la
     * <strong>rubrique</strong> du modele legal — la ligne entre donc en
     * « Autres », marquee <em>a classer</em>, et c'est ce marquage qui empeche
     * de deposer au greffe un etat dont la moitie des montants sont en
     * « Autres » sans que personne l'ait vu.
     *
     * <p>Le libelle est repris de la communication, ou du nom de la
     * contrepartie a defaut. Il est rarement bon ; il est toujours mieux que
     * vide, et il se corrige a la relecture.</p>
     */
    @Transactional
    public CashEntry depuisLigne(fr.clubsportif.presences.domain.BankTransaction ligne, Monitor auteur) {
        CashEntry entry = new CashEntry();
        entry.setClub(ligne.getClub());
        entry.setDirection(ligne.isCredit() ? CashDirection.RECETTE : CashDirection.DEPENSE);
        entry.setCategory(ligne.isCredit() ? CashCategory.AUTRES_RECETTES : CashCategory.AUTRES_DEPENSES);
        entry.setEntryDate(ligne.getValueDate());
        entry.setAmountCents(Math.abs(ligne.getAmountCents()));
        entry.setPaymentMethod(PaymentMethod.BANQUE);
        entry.setLabel(libelleDe(ligne));
        // La piece, quand le fichier en portait une. Le moyen reste BANQUE
        // au-dessus : une ligne venue d'un extrait a ete payee par la banque,
        // il n'y a rien a deduire.
        entry.setDocumentRef(ligne.getDocumentRef());
        entry.setCounterpartyName(ligne.getCounterpartyName());
        entry.setCounterpartyIban(ligne.getCounterpartyIban());
        entry.setStructuredReference(ligne.getStructuredReference());
        entry.setToClassify(true);
        entry.setCreatedAt(Instant.now());
        entry.setCreatedBy(auteur);
        return repository.save(entry);
    }

    /** Les mouvements de l'exercice qui attendent encore une rubrique. */
    @Transactional(readOnly = true)
    public long aClasser(Long clubId, int annee) {
        long compte = 0;
        for (CashEntry entry : livre(clubId, annee)) {
            if (entry.isToClassify()) {
                compte++;
            }
        }
        return compte;
    }

    /**
     * Un libelle de depart. La communication d'abord — c'est ce que la personne
     * a ecrit au moment du virement — puis le nom d'en face.
     */
    private String libelleDe(fr.clubsportif.presences.domain.BankTransaction ligne) {
        // Le libelle de la banque, puis son recit — chez ING, « Libelles » suivi
        // de « Details du mouvement ». La premiere colonne donne l'intitule, la
        // seconde ce qui s'est reellement passe ; l'une sans l'autre laisse
        // souvent une ligne qu'on ne sait pas classer six mois plus tard.
        StringBuilder texte = new StringBuilder();
        ajouter(texte, ligne.getCommunication());
        ajouter(texte, ligne.getDetails());
        if (texte.length() == 0) {
            ajouter(texte, ligne.getCounterpartyName());
        }
        if (texte.length() == 0) {
            texte.append(ligne.isCredit() ? "Recette bancaire" : "Depense bancaire");
        }
        String propre = texte.toString().replaceAll("\\s+", " ").trim();
        return propre.length() > 200 ? propre.substring(0, 200) : propre;
    }

    private void ajouter(StringBuilder texte, String morceau) {
        if (morceau == null || morceau.isBlank()) {
            return;
        }
        if (texte.length() > 0) {
            texte.append(' ');
        }
        texte.append(morceau.trim());
    }

    @Transactional
    public void supprimer(Long id) {
        CashEntry entry = require(id);
        repository.delete(entry);
    }

    private PaymentMethod methode(String nom) {
        for (PaymentMethod methode : PaymentMethod.values()) {
            if (methode.name().equals(nom)) {
                return methode;
            }
        }
        return PaymentMethod.BANQUE;
    }

    private String vide(String valeur) {
        return valeur == null || valeur.isBlank() ? null : valeur.trim();
    }

    // ---------------------------------------------------------------- vues

    /**
     * Une rubrique legale, son total, et ce qui la compose.
     *
     * @param lignesDuPlan combien des premieres sous-lignes viennent du plan
     *                     comptable. Celles d'apres sont des libelles qui n'y
     *                     figurent pas : l'ecran les distingue, parce qu'une
     *                     ligne hors plan est le signe qu'il faut soit choisir
     *                     une ligne existante, soit enrichir le plan.
     */
    public record Rubrique(String libelle, long cents, List<Ligne> details, int lignesDuPlan) {

        public String getLibelle() {
            return libelle;
        }

        public String getMontant() {
            return CashEntry.format(cents);
        }

        public List<Ligne> getDetails() {
            return details;
        }

        public boolean isVide() {
            return cents == 0 && details.isEmpty();
        }

        /** Une rubrique a zero n'a rien a detailler, et le dire evite une ligne vide. */
        public boolean isDetaillee() {
            return !details.isEmpty();
        }

        public int getLignesDuPlan() {
            return lignesDuPlan;
        }

        /** Des libelles qui ne figurent dans aucune ligne du plan. */
        public boolean isAvecHorsPlan() {
            return details.size() > lignesDuPlan;
        }
    }

    /** Une ligne de synthese : une rubrique, un total en centimes. */
    public record Ligne(String libelle, long cents) {

        public String getLibelle() {
            return libelle;
        }

        public String getMontant() {
            return CashEntry.format(cents);
        }

        /**
         * Le montant brut, pour la barre de recherche.
         *
         * <p>Les gabarits lisent des {@code getX()}, y compris sur un record :
         * l'accesseur canonique {@code cents()} ne suffit pas a SpEL. Sans ce
         * getteur, l'attribut porterait une chaine vide et les totaux
         * recalcules sous un filtre tomberaient tous a zero — sans la moindre
         * erreur pour le dire.</p>
         */
        public long getCents() {
            return cents;
        }

        public boolean isVide() {
            return cents == 0;
        }
    }

    /** Les totaux d'un exercice. Tout est en centimes ; le formatage vient apres. */
    public record Totaux(long recettes, long depenses, long banque, long caisse) {

        public long solde() {
            return recettes - depenses;
        }

        public String getRecettes() {
            return CashEntry.format(recettes);
        }

        public String getDepenses() {
            return CashEntry.format(depenses);
        }

        public String getSolde() {
            return CashEntry.format(solde());
        }

        public String getBanque() {
            return CashEntry.format(banque);
        }

        public String getCaisse() {
            return CashEntry.format(caisse);
        }

        /** Un solde negatif se signale : il change la couleur, pas seulement le signe. */
        public boolean isDeficit() {
            return solde() < 0;
        }
    }
}
