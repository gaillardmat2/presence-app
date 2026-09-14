package fr.clubsportif.presences.service;

import fr.clubsportif.presences.domain.BankStatement;
import fr.clubsportif.presences.domain.BankTransaction;
import fr.clubsportif.presences.domain.CashEntry;
import fr.clubsportif.presences.domain.Club;
import fr.clubsportif.presences.domain.Monitor;
import fr.clubsportif.presences.domain.StatementFormat;
import fr.clubsportif.presences.domain.BankCsvMapping;
import fr.clubsportif.presences.repository.BankCsvMappingRepository;
import fr.clubsportif.presences.repository.BankStatementRepository;
import fr.clubsportif.presences.repository.BankTransactionRepository;
import fr.clubsportif.presences.security.AccessGuard;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Import d'un extrait bancaire.
 *
 * <h2>Un import est un objet, pas un evenement</h2>
 * Chaque fichier importe laisse une ligne dans {@code bank_statement}. C'est ce
 * qui permet de le <strong>defaire</strong> : un fichier importe deux fois, ou
 * dans le mauvais club, se supprime d'un geste au lieu de se traquer ligne par
 * ligne.
 *
 * <h2>Les doublons sont ignores, pas refuses</h2>
 * Une ligne deja presente — meme empreinte, meme club — est sautee, et l'import
 * dit combien il en a saute. Refuser tout le fichier serait absurde : les
 * extraits se chevauchent par nature, on telecharge « le mois » et il recouvre
 * les derniers jours du precedent.
 */
@Service
public class BankImportService {

    private static final Logger log = LoggerFactory.getLogger(BankImportService.class);

    /** Un extrait est un fichier texte : quelques centaines de kilooctets au plus. */
    private static final long MAX_BYTES = 4L * 1024 * 1024;

    private final BankStatementRepository statements;
    private final BankTransactionRepository transactions;
    private final CodaParser coda;
    private final BankCsvParser csv;
    private final BankCsvMappingRepository mappings;
    private final CashBookService livre;
    private final AccessGuard guard;

    public BankImportService(BankStatementRepository statements,
                             BankTransactionRepository transactions,
                             CodaParser coda,
                             BankCsvParser csv,
                             BankCsvMappingRepository mappings,
                             CashBookService livre,
                             AccessGuard guard) {
        this.statements = statements;
        this.transactions = transactions;
        this.coda = coda;
        this.csv = csv;
        this.mappings = mappings;
        this.livre = livre;
        this.guard = guard;
    }

    /** Refus presentable : il dit quoi faire, pas ce qui a plante. */
    public static class ImportException extends RuntimeException {
        public ImportException(String message) {
            super(message);
        }
    }

    /** Ce qu'un import a produit, tel qu'on le raconte a l'ecran. */
    public record Resultat(BankStatement extrait, int inscrits, int doublons) {

        public int getInscrits() {
            return inscrits;
        }

        public int getDoublons() {
            return doublons;
        }
    }

    // -------------------------------------------------------------- lecture

    @Transactional(readOnly = true)
    public List<BankStatement> extraits(Long clubId) {
        guard.requireClubAccess(clubId);
        return statements.findByClubIdOrderByImportedAtDesc(clubId);
    }

    /**
     * Les extraits de l'exercice : ceux qui portent au moins une ligne dans
     * l'annee affichee.
     *
     * <p>Le critere est la date des mouvements, jamais la date d'import — on
     * importe en janvier l'extrait de decembre. Les extraits sans aucune ligne
     * (tout etait deja present) sont ajoutes a part : ils n'appartiennent a
     * aucun exercice, et les cacher completement laisserait croire qu'un import
     * n'a pas eu lieu.</p>
     */
    @Transactional(readOnly = true)
    public List<BankStatement> extraitsDeLExercice(Long clubId, int annee) {
        guard.requireClubAccess(clubId);
        List<BankStatement> liste = new ArrayList<>(statements.ofPeriod(clubId,
                LocalDate.of(annee, 1, 1), LocalDate.of(annee, 12, 31)));
        for (BankStatement vide : statements.sansLigne(clubId)) {
            if (!liste.contains(vide)) {
                liste.add(vide);
            }
        }
        return liste;
    }

    /**
     * Le dernier exercice qui porte des mouvements bancaires, ou 0.
     *
     * <p>Ouvrir la banque sur l'annee en cours est le bon defaut jusqu'au jour
     * ou elle est vide : on vient d'importer une annee entiere, l'ecran affiche
     * « aucun mouvement », et rien ne dit que les lignes dorment un exercice
     * plus tot. C'est exactement ce qui s'est passe.</p>
     */
    @Transactional(readOnly = true)
    public int dernierExercice(Long clubId) {
        LocalDate derniere = transactions.derniereDate(clubId);
        return derniere == null ? 0 : derniere.getYear();
    }

    /** Le reglage des colonnes CSV de ce club pour cette banque, ou null. */
    @Transactional(readOnly = true)
    public BankCsvMapping reglage(Long clubId, fr.clubsportif.presences.domain.Banque banque) {
        if (banque == null) {
            return null;
        }
        return mappings.findByClubIdAndBank(clubId, banque).orElse(null);
    }

    /** Tous les reglages du club, une banque par ligne. */
    @Transactional(readOnly = true)
    public List<BankCsvMapping> reglages(Long clubId) {
        return mappings.findByClubIdOrderByBankAsc(clubId);
    }

    @Transactional(readOnly = true)
    public List<BankTransaction> lignes(Long clubId, int annee) {
        guard.requireClubAccess(clubId);
        return transactions.ofPeriod(clubId, LocalDate.of(annee, 1, 1), LocalDate.of(annee, 12, 31));
    }

    @Transactional(readOnly = true)
    public List<BankTransaction> lignesDe(Long statementId) {
        BankStatement extrait = requireExtrait(statementId);
        return transactions.findByStatementIdOrderByValueDateAscIdAsc(extrait.getId());
    }

    /**
     * Inscrit au livre les lignes d'un exercice qui n'y sont pas encore.
     *
     * <p>Pour les extraits importes avant que l'inscription automatique
     * n'existe : sans ce rattrapage, il faudrait supprimer et reimporter, ce
     * qui emporterait au passage tout travail deja fait sur ces lignes.</p>
     *
     * @return le nombre de mouvements crees
     */
    @Transactional
    public int inscrireAuLivre(Long clubId, int annee, Monitor auteur) {
        guard.requireClubAccess(clubId);
        int crees = 0;
        for (BankTransaction ligne : transactions.ofPeriod(clubId,
                LocalDate.of(annee, 1, 1), LocalDate.of(annee, 12, 31))) {
            if (ligne.isMatched()) {
                continue;
            }
            CashEntry mouvement = livre.depuisLigne(ligne, auteur);
            ligne.setMatchedEntry(mouvement);
            ligne.setMatchedAt(Instant.now());
            ligne.setMatchedBy(auteur);
            transactions.save(ligne);
            crees++;
        }
        log.info("Rattrapage : {} mouvement(s) inscrits au livre pour le club {} ({})",
                crees, clubId, annee);
        return crees;
    }

    /**
     * Un groupe de mouvements identiques, tel qu'on le montre avant d'effacer.
     */
    public record LigneDouble(String date, String libelle, String montant, String sens, int copies) {

        public String getDate() {
            return date;
        }

        public String getLibelle() {
            return libelle;
        }

        public String getMontant() {
            return montant;
        }

        public String getSens() {
            return sens;
        }

        public int getCopies() {
            return copies;
        }

        /** Les copies en trop : une seule survit. */
        public int getEnTrop() {
            return copies - 1;
        }
    }

    /** Ce qu'un nettoyage effacerait, montre avant de le faire. */
    public record ApercuDoublons(List<LigneDouble> lignes, int aEffacer, List<BankStatement> extraits) {

        public List<LigneDouble> getLignes() {
            return lignes;
        }

        public int getAEffacer() {
            return aEffacer;
        }

        public List<BankStatement> getExtraits() {
            return extraits;
        }

        public boolean isVide() {
            return lignes.isEmpty();
        }
    }

    /**
     * Ce qu'un nettoyage des doublons effacerait, sans rien effacer.
     *
     * <p>Un ecran de confirmation qui dit « des doublons vont etre supprimes »
     * ne renseigne personne : le seul moment ou l'on peut juger, c'est en
     * voyant les lignes. Cette methode existe pour cela, et pour nommer les
     * extraits concernes — l'utilisateur decide alors s'il veut aussi les
     * emporter.</p>
     */
    @Transactional(readOnly = true)
    public ApercuDoublons apercuDesDoublons(Long clubId, int annee) {
        guard.requireClubAccess(clubId);

        List<LigneDouble> lignes = new ArrayList<>();
        java.util.Map<Long, BankStatement> extraits = new java.util.LinkedHashMap<>();
        int aEffacer = 0;

        for (List<CashEntry> groupe : groupesEnDouble(clubId, annee)) {
            CashEntry premier = groupe.get(0);
            lignes.add(new LigneDouble(
                    premier.getEntryDate() == null ? "—" : premier.getEntryDate().toString(),
                    premier.getLabel(),
                    premier.getAmountLabel(),
                    premier.getDirection() == null ? "—" : premier.getDirection().getLabel(),
                    groupe.size()));
            aEffacer += groupe.size() - 1;

            for (CashEntry entry : groupe) {
                for (BankTransaction ligne : transactions.findByMatchedEntryId(entry.getId())) {
                    BankStatement extrait = ligne.getStatement();
                    if (extrait != null) {
                        extraits.putIfAbsent(extrait.getId(), extrait);
                    }
                }
            }
        }
        return new ApercuDoublons(lignes, aEffacer, new ArrayList<>(extraits.values()));
    }

    /**
     * Efface les doublons du livre sur un exercice.
     *
     * <h2>D'ou viennent ces doublons</h2>
     * De l'ancienne regle de suppression. Un extrait supprime laissait derriere
     * lui les mouvements deja relus — rubrique choisie, libelle corrige — au
     * motif de ne pas effacer le travail de quelqu'un. Ces lignes restaient
     * dans le livre sans plus aucun lien avec une ligne bancaire ; le garde-fou
     * qui empeche un double import, lui, ne connait que les lignes bancaires.
     * Reimporter le meme fichier recreait donc a cote chacune de ces lignes.
     *
     * <p>La regle a change et le probleme ne reviendra pas. Restent celles qui
     * sont deja la, et les effacer une par une n'est pas une option quand il y
     * en a cinq cents.</p>
     *
     * <h2>Ce qu'il efface, et ce qu'il ne touche pas</h2>
     * Deux mouvements font doublon quand ils ont <strong>la meme date, le meme
     * sens, le meme montant et le meme libelle</strong>. C'est strict a dessein :
     * deux vraies depenses identiques le meme jour existent, et en perdre une
     * serait pire que garder un doublon. Le garde est celui qui tient encore a
     * une ligne bancaire, pour ne pas casser le rapprochement ; a defaut, le
     * plus ancien.
     *
     * <p>Un mouvement rattache a une personne — une cotisation — n'est jamais
     * candidat. Il porte le paiement de quelqu'un, et une fiche de membre qui
     * perd un versement est un degat qu'on ne repere pas.</p>
     *
     * @param avecLesExtraits emporte aussi les extraits d'ou venaient ces
     *                        lignes, et donc les copies survivantes. Le
     *                        nettoyage devient alors une remise a zero : plus
     *                        rien de cet import dans le livre, le fichier peut
     *                        etre redepose. Le dedoublonnage passe <em>avant</em>
     *                        la suppression, pour que le compte annonce reste
     *                        celui des doublons.
     * @return ce qui a ete efface
     */
    @Transactional
    public Nettoyage dedoublonner(Long clubId, int annee, boolean avecLesExtraits) {
        guard.requireClubAccess(clubId);

        // Les extraits sont releves AVANT : une fois les doublons effaces,
        // certains n'ont plus de ligne qui les designe.
        List<Long> extraits = new ArrayList<>();
        if (avecLesExtraits) {
            for (BankStatement extrait : apercuDesDoublons(clubId, annee).extraits()) {
                extraits.add(extrait.getId());
            }
        }

        int effaces = 0;
        for (List<CashEntry> groupe : groupesEnDouble(clubId, annee)) {
            CashEntry garde = celuiQuOnGarde(groupe);
            for (CashEntry entry : groupe) {
                if (entry.getId().equals(garde.getId())) {
                    continue;
                }
                detacher(entry);
                livre.supprimer(entry.getId());
                effaces++;
            }
        }

        int extraitsEffaces = 0;
        int mouvementsDesExtraits = 0;
        for (Long id : extraits) {
            if (statements.findById(id).isEmpty()) {
                continue;
            }
            Suppression bilan = supprimer(id);
            extraitsEffaces++;
            mouvementsDesExtraits += bilan.mouvementsEffaces();
        }

        log.info("Dedoublonnage du club {} ({}) : {} doublon(s), {} extrait(s) et {} mouvement(s) avec eux",
                clubId, annee, effaces, extraitsEffaces, mouvementsDesExtraits);
        return new Nettoyage(effaces, extraitsEffaces, mouvementsDesExtraits);
    }

    /** Ce qu'une remise a zero a emporte. */
    public record RemiseAZero(int mouvements, int cotisations, int extraits, int lignes) {

        public int getMouvements() {
            return mouvements;
        }

        public int getCotisations() {
            return cotisations;
        }

        public int getExtraits() {
            return extraits;
        }

        public int getLignes() {
            return lignes;
        }
    }

    /**
     * Efface <strong>tout</strong> le livre d'un exercice, doublons ou non.
     *
     * <h2>Ce n'est pas le dedoublonnage, et il ne faut pas les confondre</h2>
     * Le dedoublonnage garde un exemplaire de chaque ligne et epargne les
     * cotisations : c'est une reparation. Celle-ci n'epargne rien — les
     * mouvements venus de la banque, ceux saisis a la main, et les cotisations
     * rattachees a un membre partent tous. Un versement efface disparait aussi
     * de la fiche du membre qui l'avait paye, et rien ne le lui rendra : c'est
     * la raison pour laquelle l'ecran fait recopier l'annee et annonce le
     * nombre de cotisations concernees avant d'agir.
     *
     * <p>Elle existe parce que la reparation ligne par ligne n'a pas de sens
     * quand un exercice entier est a refaire : on vide, on reimporte, on
     * reclasse. Le solde d'ouverture, lui, n'est pas un mouvement du livre et
     * reste — le saisir de nouveau serait une erreur de plus a commettre.</p>
     *
     * @param avecLesExtraits emporte aussi les extraits de l'exercice, pour que
     *                        le fichier puisse etre redepose. Les mouvements
     *                        etant deja partis, il ne reste alors que les lignes
     *                        bancaires a retirer.
     */
    @Transactional
    public RemiseAZero viderToutLeLivre(Long clubId, int annee, boolean avecLesExtraits) {
        guard.requireClubAccess(clubId);

        int mouvements = 0;
        int cotisations = 0;
        for (CashEntry entry : new ArrayList<>(livre.livre(clubId, annee))) {
            if (entry.getPerson() != null) {
                cotisations++;
            }
            detacher(entry);
            livre.supprimer(entry.getId());
            mouvements++;
        }

        int extraits = 0;
        int lignes = 0;
        if (avecLesExtraits) {
            NettoyageExercice bilan = viderLExercice(clubId, annee);
            extraits = bilan.extraits();
            lignes = bilan.lignes();
        }

        log.warn("Livre de l'exercice {} vide pour le club {} : {} mouvement(s) dont {} cotisation(s), "
                + "{} extrait(s) et {} ligne(s) bancaire(s)",
                annee, clubId, mouvements, cotisations, extraits, lignes);
        return new RemiseAZero(mouvements, cotisations, extraits, lignes);
    }

    /** Ce qu'un nettoyage a emporte. */
    public record Nettoyage(int doublons, int extraits, int mouvementsDesExtraits) {

        public int getDoublons() {
            return doublons;
        }

        public int getExtraits() {
            return extraits;
        }

        public int getMouvementsDesExtraits() {
            return mouvementsDesExtraits;
        }

        public boolean isRienFait() {
            return doublons == 0 && extraits == 0;
        }
    }

    /**
     * Les groupes de mouvements identiques d'un exercice, deux copies au moins.
     *
     * <p>La cle est volontairement stricte : date, sens, montant et libelle.
     * Elle ignore la casse et les espaces de bord du libelle — « T-shirt » et
     * « T-SHIRT  » sont la meme ligne — et rien de plus.</p>
     */
    private List<List<CashEntry>> groupesEnDouble(Long clubId, int annee) {
        java.util.Map<String, List<CashEntry>> parCle = new java.util.LinkedHashMap<>();
        for (CashEntry entry : livre.livre(clubId, annee)) {
            if (entry.getPerson() != null) {
                continue;
            }
            String cle = entry.getEntryDate() + "|" + entry.getDirection() + "|"
                    + entry.getAmountCents() + "|"
                    + (entry.getLabel() == null ? "" : entry.getLabel().trim().toLowerCase(Locale.ROOT));
            parCle.computeIfAbsent(cle, k -> new ArrayList<>()).add(entry);
        }
        List<List<CashEntry>> doubles = new ArrayList<>();
        for (List<CashEntry> groupe : parCle.values()) {
            if (groupe.size() > 1) {
                doubles.add(groupe);
            }
        }
        return doubles;
    }

    /** Defait le lien bancaire avant d'effacer un mouvement. */
    private void detacher(CashEntry entry) {
        for (BankTransaction ligne : transactions.findByMatchedEntryId(entry.getId())) {
            ligne.setMatchedEntry(null);
            ligne.setMatchedAt(null);
            ligne.setMatchedBy(null);
            transactions.save(ligne);
        }
    }

    /** Celui qui tient encore a une ligne bancaire ; a defaut, le plus ancien. */
    private CashEntry celuiQuOnGarde(List<CashEntry> groupe) {
        for (CashEntry entry : groupe) {
            if (!transactions.findByMatchedEntryId(entry.getId()).isEmpty()) {
                return entry;
            }
        }
        CashEntry plusAncien = groupe.get(0);
        for (CashEntry entry : groupe) {
            if (entry.getId() < plusAncien.getId()) {
                plusAncien = entry;
            }
        }
        return plusAncien;
    }

    @Transactional(readOnly = true)
    public BankStatement requireExtrait(Long id) {
        BankStatement extrait = statements.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Extrait introuvable"));
        guard.requireClubAccess(extrait.getClub().getId());
        return extrait;
    }

    @Transactional(readOnly = true)
    public long nonRapprochees(Long clubId) {
        return transactions.countByClubIdAndMatchedEntryIsNull(clubId);
    }

    // ------------------------------------------------------------- ecriture

    /**
     * Importe un fichier dans le livre d'un club.
     *
     * @param format le format annonce par la personne. On ne le devine pas : un
     *               CSV mal pris pour un CODA rendrait des lignes vides plutot
     *               qu'une erreur, et personne ne saurait pourquoi.
     */
    @Transactional
    public Resultat importer(Club club, MultipartFile fichier, StatementFormat format,
                             fr.clubsportif.presences.domain.Banque origine, Monitor auteur) {
        if (fichier == null || fichier.isEmpty()) {
            throw new ImportException("Aucun fichier n'a ete recu.");
        }
        if (fichier.getSize() > MAX_BYTES) {
            throw new ImportException("Le fichier depasse 4 Mo. Importez un extrait a la fois.");
        }
        guard.requireClubAccess(club.getId());
        return inscrire(club, texte(fichier), format,
                nomPropre(fichier.getOriginalFilename(), format),
                fr.clubsportif.presences.domain.StatementSource.MANUEL, null, origine, auteur);
    }

    /**
     * Inscrit un extrait deja lu.
     *
     * <p>Sans garde d'acces : elle est faite par les appelants, chacun a sa
     * facon. Le depot manuel verifie que la personne administre le club ; la
     * releve automatique, elle, n'a personne devant l'ecran — c'est l'IBAN du
     * fichier qui a designe le club, et aucun droit humain n'entre en jeu.</p>
     */
    @Transactional
    public Resultat inscrire(Club club,
                             String contenu,
                             StatementFormat format,
                             String nomFichier,
                             fr.clubsportif.presences.domain.StatementSource source,
                             String expediteur,
                             Monitor auteur) {
        return inscrire(club, contenu, format, nomFichier, source, expediteur, null, auteur);
    }

    /**
     * @param origine la banque declaree, ou null quand personne ne l'a dite —
     *                une releve automatique par boite mail, par exemple. Elle
     *                choisit alors le reglage de colonnes a appliquer et le
     *                profil d'en-tetes a essayer en premier.
     */
    @Transactional
    public Resultat inscrire(Club club,
                             String contenu,
                             StatementFormat format,
                             String nomFichier,
                             fr.clubsportif.presences.domain.StatementSource source,
                             String expediteur,
                             fr.clubsportif.presences.domain.Banque origine,
                             Monitor auteur) {
        List<MouvementBancaire> mouvements;
        try {
            // Le reglage se cherche par club ET par banque. Sans la banque, on
            // n'en applique aucun : appliquer « le » reglage du club reviendrait
            // a lire un fichier Belfius avec les colonnes d'ING, ce qui ne rend
            // pas une erreur mais des lignes fausses.
            BankCsvMapping reglage = origine == null
                    ? null
                    : mappings.findByClubIdAndBank(club.getId(), origine).orElse(null);
            mouvements = format == StatementFormat.CODA
                    ? coda.lire(contenu)
                    : csv.lire(contenu, reglage, origine);
        } catch (CodaParser.CodaException | BankCsvParser.CsvException e) {
            throw new ImportException(e.getMessage());
        }

        BankStatement extrait = new BankStatement();
        extrait.setClub(club);
        extrait.setFormat(format);
        extrait.setBank(origine);
        extrait.setFileName(nomFichier);
        extrait.setSource(source);
        extrait.setSender(expediteur);
        extrait.setImportedAt(Instant.now());
        extrait.setImportedBy(auteur);
        extrait.setLineCount(0);
        statements.save(extrait);

        int inscrits = 0;
        int doublons = 0;
        // Les empreintes vues dans CE fichier, en plus de celles deja en base :
        // un extrait peut se repeter lui-meme, et la contrainte d'unicite
        // ferait alors echouer toute la transaction au lieu d'une ligne.
        List<String> vues = new ArrayList<>();

        for (MouvementBancaire mouvement : mouvements) {
            String empreinte = mouvement.empreinte();
            if (vues.contains(empreinte)
                    || transactions.findByClubIdAndExternalRef(club.getId(), empreinte).isPresent()) {
                doublons++;
                continue;
            }
            vues.add(empreinte);

            BankTransaction ligne = new BankTransaction();
            ligne.setClub(club);
            ligne.setStatement(extrait);
            ligne.setValueDate(mouvement.valeur());
            ligne.setAmountCents(mouvement.centimesSignes());
            ligne.setCounterpartyName(mouvement.contrepartie());
            ligne.setCounterpartyIban(mouvement.iban());
            ligne.setCommunication(mouvement.communication());
            ligne.setDetails(mouvement.details());
            ligne.setStructuredReference(mouvement.structuree());
            ligne.setDocumentRef(mouvement.piece());
            ligne.setExternalRef(empreinte);
            transactions.save(ligne);

            // Le livre se remplit dans la foulee, et la ligne est rapprochee du
            // mouvement qu'elle vient de creer. Le mouvement arrive en rubrique
            // « Autres », marque A CLASSER : la banque ne connait pas les
            // rubriques du modele legal, et personne ne doit pouvoir deposer un
            // etat sans avoir relu les siennes.
            // Nom distinct de la variable de boucle : « mouvement » designe deja
            // la ligne lue dans le fichier de la banque. Reutiliser le mot pour
            // l'ecriture du livre ne compile pas.
            CashEntry ecriture = livre.depuisLigne(ligne, auteur);
            ligne.setMatchedEntry(ecriture);
            ligne.setMatchedAt(Instant.now());
            ligne.setMatchedBy(auteur);
            transactions.save(ligne);

            inscrits++;
        }

        extrait.setLineCount(inscrits);
        statements.save(extrait);

        log.info("Extrait {} importe pour le club {} : {} lignes inscrites, {} doublons ignores",
                extrait.getFileName(), club.getId(), inscrits, doublons);
        return new Resultat(extrait, inscrits, doublons);
    }

    @Transactional(readOnly = true)
    public BankTransaction requireLigne(Long id) {
        BankTransaction ligne = transactions.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Ligne introuvable"));
        guard.requireClubAccess(ligne.getClub().getId());
        return ligne;
    }

    /**
     * Rattache une ligne d'extrait a un mouvement du livre.
     *
     * <p>C'est le rapprochement, dans le sens ou il se fait le plus souvent :
     * on part de la ligne bancaire, on inscrit le mouvement qu'elle represente,
     * et le lien se pose au moment de l'enregistrement. Les deux doivent
     * appartenir au meme club — rapprocher au travers de deux clubs n'aurait
     * aucun sens comptable et cacherait une erreur de saisie.</p>
     */
    @Transactional
    public void rapprocher(Long ligneId, CashEntry mouvement, Monitor auteur) {
        BankTransaction ligne = requireLigne(ligneId);
        if (!ligne.getClub().getId().equals(mouvement.getClub().getId())) {
            throw new ImportException("Cette ligne bancaire appartient a un autre club.");
        }
        ligne.setMatchedEntry(mouvement);
        ligne.setMatchedAt(Instant.now());
        ligne.setMatchedBy(auteur);
        transactions.save(ligne);
    }

    /** Defait un rapprochement, sans toucher au mouvement ni a la ligne. */
    @Transactional
    public void separer(Long ligneId) {
        BankTransaction ligne = requireLigne(ligneId);
        ligne.setMatchedEntry(null);
        ligne.setMatchedAt(null);
        ligne.setMatchedBy(null);
        transactions.save(ligne);
    }

    /** Ce qu'un vidage d'exercice a emporte. */
    public record NettoyageExercice(int extraits, int lignes, int mouvements, int lignesHorsExercice) {

        public boolean isVide() {
            return extraits == 0;
        }
    }

    /**
     * Supprime tous les extraits qui portent des lignes sur un exercice, et
     * avec eux ce qu'ils avaient inscrit au livre.
     *
     * <h2>Ce que « le livre correspondant » veut dire exactement</h2>
     * Les mouvements <strong>nes de ces imports</strong>, et eux seuls. Une
     * saisie faite a la main, une cotisation encaissee en especes, un solde
     * d'ouverture : rien de tout cela ne vient d'un extrait et rien de tout
     * cela ne part. Vider le livre entier serait plus simple a expliquer et
     * detruirait du travail qu'aucun reimport ne rendrait.
     *
     * <h2>Le cas qui merite d'etre annonce</h2>
     * Un extrait telecharge a cheval sur deux annees — decembre et janvier —
     * porte des lignes des deux cotes. Le supprimer parce qu'il touche 2025
     * emporte aussi ses lignes de 2024 : on ne peut pas retirer la moitie d'un
     * import sans casser le lien qui permet de le defaire. Ces lignes sont
     * comptees et le message le dit, plutot que de les faire disparaitre en
     * silence.
     *
     * <p>Les extraits qui ne portent aucune ligne — tout etait deja present a
     * l'import — n'appartiennent a aucun exercice et ne sont pas touches : ils
     * figurent dans la liste de <em>toutes</em> les annees, et les emporter en
     * vidant 2025 les retirerait aussi de 2024.</p>
     */
    @Transactional
    public NettoyageExercice viderLExercice(Long clubId, int annee) {
        guard.requireClubAccess(clubId);
        LocalDate debut = LocalDate.of(annee, 1, 1);
        LocalDate fin = LocalDate.of(annee, 12, 31);

        int extraits = 0;
        int lignes = 0;
        int mouvements = 0;
        int hors = 0;

        for (BankStatement extrait : new ArrayList<>(statements.ofPeriod(clubId, debut, fin))) {
            for (BankTransaction ligne : transactions.findByStatementIdOrderByValueDateAscIdAsc(extrait.getId())) {
                LocalDate date = ligne.getValueDate();
                if (date == null || date.isBefore(debut) || date.isAfter(fin)) {
                    hors++;
                }
            }
            Suppression bilan = supprimer(extrait.getId());
            extraits++;
            lignes += bilan.lignes();
            mouvements += bilan.mouvementsEffaces();
        }

        log.info("Exercice {} vide pour le club {} : {} extrait(s), {} ligne(s), {} mouvement(s) du livre",
                annee, clubId, extraits, lignes, mouvements);
        return new NettoyageExercice(extraits, lignes, mouvements, hors);
    }

    /** Ce qu'une suppression d'extrait a emporte, et ce qu'elle a laisse. */
    public record Suppression(int lignes, int mouvementsEffaces, int mouvementsConserves) {

        public int getMouvementsEffaces() {
            return mouvementsEffaces;
        }

        public int getMouvementsConserves() {
            return mouvementsConserves;
        }
    }

    /**
     * Supprime un import, ses lignes, et les mouvements de livre qu'il avait
     * cree — <strong>ceux que personne n'a relus</strong>.
     *
     * <h2>Pourquoi la regle a change</h2>
     * Elle etait « on refuse des qu'une ligne est rapprochee », parce qu'un
     * rapprochement etait alors un geste humain. Depuis que l'import inscrit au
     * livre, toutes les lignes sont rapprochees des la seconde ou elles
     * arrivent : garder cette regle aurait rendu tout extrait indestructible, y
     * compris celui qu'on vient de deposer sur le mauvais club.
     *
     * <h2>Tout part, y compris ce qui avait ete relu</h2>
     * <p>La regle a d'abord ete « on garde les mouvements relus » — rubrique
     * choisie, libelle corrige — pour ne pas effacer le travail de quelqu'un.
     * L'intention etait bonne et le resultat mauvais : ces lignes conservees
     * restaient dans le livre, detachees de tout, et le meme extrait reimporte
     * les recreait a cote. On se retrouvait avec chaque depense en double, sans
     * rien a l'ecran pour dire pourquoi.</p>
     *
     * <p>Un extrait supprime emporte donc maintenant <strong>toutes</strong>
     * les lignes qu'il avait inscrites. C'est la seule regle qui rende
     * « supprimer puis reimporter » sur : on repart du fichier, et le livre
     * dit exactement ce que le fichier dit. La suppression demande confirmation
     * et annonce combien de mouvements elle emporte — c'est la que se joue la
     * prudence, pas dans une conservation partielle que personne ne voit.</p>
     */
    @Transactional
    public Suppression supprimer(Long statementId) {
        BankStatement extrait = requireExtrait(statementId);

        List<BankTransaction> lignes = transactions.findByStatementIdOrderByValueDateAscIdAsc(extrait.getId());
        List<CashEntry> aEffacer = new ArrayList<>();
        int conserves = 0;

        for (BankTransaction ligne : lignes) {
            CashEntry mouvement = ligne.getMatchedEntry();
            if (mouvement == null) {
                continue;
            }
            // TOUT part, relu ou non — voir la note de tete de methode.
            aEffacer.add(mouvement);
            // Le lien part avant le mouvement : la cle etrangere le mettrait a
            // null de toute facon, mais l'ecrire ici rend l'ordre lisible.
            ligne.setMatchedEntry(null);
            transactions.save(ligne);
        }

        statements.delete(extrait);
        for (CashEntry mouvement : aEffacer) {
            livre.supprimer(mouvement.getId());
        }

        log.info("Extrait {} supprime : {} ligne(s), {} mouvement(s) du livre effaces",
                statementId, lignes.size(), aEffacer.size());
        return new Suppression(lignes.size(), aEffacer.size(), conserves);
    }

    // -------------------------------------------------------------- outils

    /**
     * Le fichier, en texte.
     *
     * <p>Les CODA sont produits en ISO-8859-1 ; les CSV sont souvent en UTF-8,
     * parfois avec un BOM. On lit en UTF-8 et on retombe sur le latin quand le
     * resultat contient le caractere de remplacement — c'est-a-dire quand
     * l'UTF-8 a echoue. Deviner mal l'encodage n'empeche pas de lire les
     * montants, mais transforme « Dupont Frères » en charabia dans tout le
     * livre.</p>
     */
    private String texte(MultipartFile fichier) {
        try {
            return texte(fichier.getBytes());
        } catch (IOException e) {
            throw new ImportException("Le fichier n'a pas pu etre lu.");
        }
    }

    /** Publique : la releve par boite mail travaille sur des octets, pas sur un depot. */
    public String texte(byte[] octets) {
        String utf8 = new String(octets, StandardCharsets.UTF_8);
        if (utf8.indexOf('�') >= 0) {
            return new String(octets, Charset.forName("ISO-8859-1"));
        }
        // Le BOM d'UTF-8 se retrouverait dans le premier en-tete du CSV, et la
        // colonne « Date » ne serait plus reconnue.
        return utf8.startsWith("﻿") ? utf8.substring(1) : utf8;
    }

    public String nomPropre(String original, StatementFormat format) {
        String nom = original == null ? "" : original.trim();
        int barre = Math.max(nom.lastIndexOf('/'), nom.lastIndexOf('\\'));
        if (barre >= 0) {
            nom = nom.substring(barre + 1);
        }
        nom = nom.replaceAll("[\\p{Cntrl}]", "").trim();
        if (nom.isEmpty()) {
            nom = "extrait." + format.name().toLowerCase(Locale.ROOT);
        }
        return nom.length() > 200 ? nom.substring(0, 200) : nom;
    }
}
