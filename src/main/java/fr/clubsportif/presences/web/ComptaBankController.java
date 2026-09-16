package fr.clubsportif.presences.web;

import fr.clubsportif.presences.domain.BankStatement;
import fr.clubsportif.presences.domain.Club;
import fr.clubsportif.presences.domain.StatementFormat;
import fr.clubsportif.presences.security.AccessGuard;
import fr.clubsportif.presences.security.CurrentUser;
import fr.clubsportif.presences.domain.BankCsvMapping;
import fr.clubsportif.presences.repository.BankCsvMappingRepository;
import fr.clubsportif.presences.service.BankCsvParser;
import fr.clubsportif.presences.service.BankImportService;
import fr.clubsportif.presences.service.BankMailboxService;
import fr.clubsportif.presences.service.CashBookService;
import fr.clubsportif.presences.service.ClubService;
import fr.clubsportif.presences.service.OpeningBalanceService;
import fr.clubsportif.presences.service.ExerciceExportService;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * Le compte en banque du club : importer les extraits, et sortir l'exercice.
 *
 * <h2>Le format est declare, pas devine</h2>
 * Un CSV pris pour un CODA ne produirait pas une erreur mais des lignes vides,
 * et personne ne saurait pourquoi. La personne dit donc ce qu'elle importe.
 *
 * <h2>Le club se resout avant toute lecture</h2>
 * Comme partout dans la comptabilite : celui demande s'il est accessible, le
 * club actif sinon, et un identifiant inaccessible est refuse plutot que
 * silencieusement remplace.
 */
@Controller
@RequestMapping("/compta")
public class ComptaBankController {

    private final BankImportService banque;
    private final BankMailboxService boite;
    private final CashBookService comptabilite;
    private final ExerciceExportService export;
    private final ClubService clubService;
    private final CurrentUser currentUser;
    private final AccessGuard guard;
    private final BankCsvParser csv;
    private final BankCsvMappingRepository reglages;
    private final OpeningBalanceService ouvertures;

    public ComptaBankController(BankImportService banque,
                                BankMailboxService boite,
                                CashBookService comptabilite,
                                ExerciceExportService export,
                                ClubService clubService,
                                CurrentUser currentUser,
                                AccessGuard guard,
                                BankCsvParser csv,
                                BankCsvMappingRepository reglages,
                                OpeningBalanceService ouvertures) {
        this.banque = banque;
        this.boite = boite;
        this.comptabilite = comptabilite;
        this.export = export;
        this.clubService = clubService;
        this.currentUser = currentUser;
        this.guard = guard;
        this.csv = csv;
        this.reglages = reglages;
        this.ouvertures = ouvertures;
    }

    // -------------------------------------------------------------- banque

    @GetMapping("/banque")
    public String banque(@RequestParam(value = "club", required = false) Long clubId,
                         @RequestParam(value = "annee", required = false) Integer annee,
                         Model model) {

        List<Club> clubs = clubsVisibles();
        if (clubs.isEmpty()) {
            return "compta/sans-club";
        }
        Club club = clubChoisi(clubs, clubId);
        int exercice = exercice(annee);

        // Personne n'a demande 2026 : c'est le defaut. Si cet exercice est vide
        // et qu'un autre porte des mouvements, on ouvre sur celui-la — un ecran
        // vide alors que 561 lignes dorment un an plus tot est une impasse
        // silencieuse, et c'est celle qu'on a rencontree.
        int dernier = banque.dernierExercice(club.getId());
        boolean redirige = false;
        if (annee == null && dernier > 0 && banque.lignes(club.getId(), exercice).isEmpty()) {
            exercice = dernier;
            redirige = true;
        }

        contexte(model, club, clubs, exercice);
        // Toujours pose, meme faux : le gabarit l'ecrit dans une operation
        // (« ... and !exerciceRedirige »), et SpEL ne sait pas convertir un
        // attribut absent en booleen — c'est une erreur 500, pas un « faux ».
        model.addAttribute("exerciceRedirige", redirige);
        model.addAttribute("dernierExercice", dernier);
        model.addAttribute("nonInscrites", banque.nonRapprochees(club.getId()));
        model.addAttribute("extraits", banque.extraitsDeLExercice(club.getId(), exercice));
        model.addAttribute("reglages", banque.reglages(club.getId()));
        model.addAttribute("banques", fr.clubsportif.presences.domain.Banque.values());
        model.addAttribute("banqueDefaut", fr.clubsportif.presences.domain.Banque.defaut());
        model.addAttribute("lignes", banque.lignes(club.getId(), exercice));
        model.addAttribute("formats", StatementFormat.values());
        model.addAttribute("boiteConfiguree", boite.isConfiguree());
        model.addAttribute("boiteSansExpediteur", boite.isSansExpediteur());
        model.addAttribute("derniereReleve", boite.getDernier());
        return "compta/banque";
    }

    @PostMapping("/banque/importer")
    public String importer(@RequestParam(value = "club", required = false) Long clubId,
                           @RequestParam("format") String format,
                           @RequestParam(value = "banque", required = false) String origine,
                           @RequestParam("fichier") MultipartFile fichier,
                           RedirectAttributes redirect) {

        List<Club> clubs = clubsVisibles();
        if (clubs.isEmpty()) {
            return "redirect:/compta";
        }
        Club club = clubChoisi(clubs, clubId);

        try {
            BankImportService.Resultat resultat = banque.importer(
                    club, fichier, StatementFormat.valueOf(format),
                    fr.clubsportif.presences.domain.Banque.lire(origine),
                    currentUser.requireMonitor());

            redirect.addFlashAttribute("info", resultat.inscrits() + " ligne(s) importee(s)"
                    + (resultat.doublons() == 0
                       ? "."
                       : ", " + resultat.doublons() + " deja presente(s) et ignoree(s)."));
            return "redirect:/compta/banque/extrait/" + resultat.extrait().getId();

        } catch (BankImportService.ImportException e) {
            // Le message du lecteur dit ce qui manque — quels en-tetes ont ete
            // vus, par exemple. Le remplacer par « import impossible » serait
            // retirer exactement ce qui permet de corriger.
            redirect.addFlashAttribute("error", e.getMessage());
            return "redirect:/compta/banque?club=" + club.getId();
        } catch (IllegalArgumentException e) {
            redirect.addFlashAttribute("error", "Format d'extrait inconnu.");
            return "redirect:/compta/banque?club=" + club.getId();
        }
    }

    // ------------------------------------------------- reglage des colonnes

    /**
     * Regle les colonnes d'un CSV, depuis le fichier reel.
     *
     * <h2>Pourquoi pas un profil par banque</h2>
     * Ecrire dans le code un profil « Belfius », un profil « ING » et ainsi de
     * suite aurait l'air plus simple. Ce serait vrai jusqu'au premier
     * changement d'export : personne, cote club, ne pourrait le corriger, et il
     * faudrait une mise en production pour un nom de colonne. Ici la personne
     * depose son fichier, voit ses propres en-tetes et ses propres lignes, et
     * designe les colonnes. Le reglage est retenu et reapplique.
     */
    @PostMapping("/banque/colonnes")
    public String colonnes(@RequestParam(value = "club", required = false) Long clubId,
                           @RequestParam("fichier") MultipartFile fichier,
                           @RequestParam(value = "banque", required = false) String origine,
                           @RequestParam(value = "ligneEntete", defaultValue = "1") int ligneEntete,
                           @RequestParam(value = "separateur", required = false) String separateur,
                           Model model,
                           RedirectAttributes redirect) {

        List<Club> clubs = clubsVisibles();
        if (clubs.isEmpty()) {
            return "compta/sans-club";
        }
        Club club = clubChoisi(clubs, clubId);

        if (fichier == null || fichier.isEmpty()) {
            redirect.addFlashAttribute("error", "Choisissez d'abord un fichier CSV.");
            return "redirect:/compta/banque?club=" + club.getId();
        }

        fr.clubsportif.presences.domain.Banque declaree =
                fr.clubsportif.presences.domain.Banque.lire(origine);
        BankCsvMapping reglage = banque.reglage(club.getId(), declaree);
        BankCsvMapping provisoire = new BankCsvMapping();
        provisoire.setHeaderLine(Math.max(1, ligneEntete));
        provisoire.setSeparator(separateur == null || separateur.isBlank() ? null : separateur);

        try {
            BankCsvParser.Apercu apercu = csv.analyser(banque.texte(fichier.getBytes()), provisoire);

            contexte(model, club, clubs, exercice(null));
            model.addAttribute("apercu", apercu);
            model.addAttribute("ligneEntete", provisoire.getHeaderLine());
            model.addAttribute("separateur", separateur);
            // Le reglage montre a l'ecran porte deja sa banque : le formulaire
            // la renvoie en champ cache, et c'est elle qui decidera quel
            // reglage est ecrase a l'enregistrement.
            BankCsvMapping affiche = reglage;
            if (affiche == null) {
                affiche = new BankCsvMapping();
                affiche.setBank(declaree);
            }
            model.addAttribute("reglage", affiche);
            model.addAttribute("banqueChoisie", declaree);
            return "compta/colonnes";

        } catch (BankCsvParser.CsvException e) {
            redirect.addFlashAttribute("error", e.getMessage());
            return "redirect:/compta/banque?club=" + club.getId();
        } catch (java.io.IOException e) {
            redirect.addFlashAttribute("error", "Le fichier n'a pas pu etre lu.");
            return "redirect:/compta/banque?club=" + club.getId();
        }
    }

    @PostMapping("/banque/colonnes/enregistrer")
    public String enregistrerColonnes(@RequestParam(value = "club", required = false) Long clubId,
                                      @ModelAttribute("reglage") BankCsvMapping saisi,
                                      RedirectAttributes redirect) {

        List<Club> clubs = clubsVisibles();
        if (clubs.isEmpty()) {
            return "redirect:/compta";
        }
        Club club = clubChoisi(clubs, clubId);

        if (saisi.getColDate() < 0
                || (saisi.getColAmount() < 0 && saisi.getColDebit() < 0 && saisi.getColCredit() < 0)) {
            redirect.addFlashAttribute("error",
                    "Il faut au minimum une colonne de date, et une colonne de montant "
                            + "(ou un couple debit / credit).");
            return "redirect:/compta/banque?club=" + club.getId();
        }

        fr.clubsportif.presences.domain.Banque declaree =
                saisi.getBank() == null ? fr.clubsportif.presences.domain.Banque.defaut() : saisi.getBank();
        BankCsvMapping reglage = reglages.findByClubIdAndBank(club.getId(), declaree)
                .orElseGet(BankCsvMapping::new);
        reglage.setClub(club);
        reglage.setBank(declaree);
        reglage.setLabel(saisi.getLabel());
        reglage.setSeparator(saisi.getSeparator());
        reglage.setHeaderLine(Math.max(1, saisi.getHeaderLine()));
        reglage.setColDate(saisi.getColDate());
        reglage.setColAmount(saisi.getColAmount());
        reglage.setColDebit(saisi.getColDebit());
        reglage.setColCredit(saisi.getColCredit());
        reglage.setColCounterparty(saisi.getColCounterparty());
        reglage.setColIban(saisi.getColIban());
        reglage.setColCommunication(saisi.getColCommunication());
        reglage.setColStructured(saisi.getColStructured());
        reglage.setColDocument(saisi.getColDocument());
        reglage.setColDetails(saisi.getColDetails());
        reglage.setDateFormat(saisi.getDateFormat() == null || saisi.getDateFormat().isBlank()
                ? null : saisi.getDateFormat().trim());
        reglage.setUpdatedAt(java.time.Instant.now());
        reglage.setUpdatedBy(currentUser.requireMonitor());
        reglages.save(reglage);

        redirect.addFlashAttribute("info",
                "Réglage enregistré pour " + declaree.getLabel()
                        + ". Il sera appliqué aux prochains imports CSV de cette banque.");
        return "redirect:/compta/banque?club=" + club.getId();
    }

    @PostMapping("/banque/colonnes/oublier")
    public String oublierColonnes(@RequestParam(value = "club", required = false) Long clubId,
                                  @RequestParam(value = "banque", required = false) String origine,
                                  @RequestParam(value = "retour", required = false) String retour,
                                  RedirectAttributes redirect) {
        List<Club> clubs = clubsVisibles();
        if (clubs.isEmpty()) {
            return "redirect:/compta";
        }
        Club club = clubChoisi(clubs, clubId);
        fr.clubsportif.presences.domain.Banque declaree =
                fr.clubsportif.presences.domain.Banque.lire(origine);
        reglages.findByClubIdAndBank(club.getId(), declaree).ifPresent(reglages::delete);
        redirect.addFlashAttribute("info",
                "Réglage " + declaree.getLabel() + " oublié : les colonnes de cette banque "
                        + "seront de nouveau reconnues automatiquement.");
        // Ce geste part de deux endroits : la liste des reglages sur l'onglet
        // Parametre, et l'ecran Banque. On revient d'ou l'on vient.
        return "parametres".equals(retour)
                ? "redirect:/compta/parametres?club=" + club.getId()
                : "redirect:/compta/banque?club=" + club.getId();
    }

    /**
     * Inscrit au livre les lignes de l'exercice qui n'y sont pas encore.
     *
     * <p>Pour les extraits importes avant que l'inscription automatique
     * n'existe. Sans ce bouton, il faudrait supprimer et reimporter.</p>
     */
    @PostMapping("/banque/inscrire-tout")
    public String inscrireTout(@RequestParam(value = "club", required = false) Long clubId,
                               @RequestParam(value = "annee", required = false) Integer annee,
                               RedirectAttributes redirect) {

        List<Club> clubs = clubsVisibles();
        if (clubs.isEmpty()) {
            return "redirect:/compta";
        }
        Club club = clubChoisi(clubs, clubId);
        int exercice = exercice(annee);

        int crees = banque.inscrireAuLivre(club.getId(), exercice, currentUser.requireMonitor());
        redirect.addFlashAttribute("info", crees == 0
                ? "Toutes les lignes de cet exercice sont déjà au livre."
                : crees + " mouvement(s) inscrits au livre, en rubrique « Autres » et marqués "
                        + "à classer. Donnez-leur leur rubrique depuis le livre.");
        return "redirect:/compta/banque?club=" + club.getId() + "&annee=" + exercice;
    }

    // ------------------------------------------------------ rapprochement

    /** Defait un rapprochement. Le mouvement du livre reste, la ligne redevient libre. */
    @PostMapping("/banque/ligne/{id}/separer")
    public String separer(@PathVariable Long id, RedirectAttributes redirect) {
        var ligne = banque.requireLigne(id);
        Long clubId = ligne.getClub().getId();
        int annee = ligne.getValueDate().getYear();
        banque.separer(id);
        redirect.addFlashAttribute("info", "Rapprochement défait. Le mouvement du livre est conservé.");
        return "redirect:/compta/banque?club=" + clubId + "&annee=" + annee;
    }

    /**
     * Releve la boite mail a la demande.
     *
     * <p>Le bouton ne double pas la tache nocturne : il la rattrape. Sur une
     * instance gratuite qui s'endort, une tache planifiee ne s'execute que si
     * le service tourne a l'heure dite — et personne ne peut le garantir.</p>
     */
    @PostMapping("/banque/relever")
    public String relever(@RequestParam(value = "club", required = false) Long clubId,
                          RedirectAttributes redirect) {

        List<Club> clubs = clubsVisibles();
        if (clubs.isEmpty()) {
            return "redirect:/compta";
        }
        Club club = clubChoisi(clubs, clubId);

        BankMailboxService.Rapport rapport = boite.relever();
        redirect.addFlashAttribute("info", rapport.extraits() == 0
                ? "Releve terminee : aucun extrait inscrit."
                : "Releve terminee : " + rapport.extraits() + " extrait(s), "
                        + rapport.lignes() + " ligne(s) inscrite(s).");
        return "redirect:/compta/banque?club=" + club.getId();
    }

    /** Ce qu'un import vient de produire : on le lit avant de s'y fier. */
    @GetMapping("/banque/extrait/{id}")
    public String extrait(@PathVariable Long id, Model model) {
        BankStatement extrait = banque.requireExtrait(id);
        Club club = extrait.getClub();
        List<Club> clubs = clubsVisibles();

        contexte(model, club, clubs, extrait.getImportedAt().atZone(
                java.time.ZoneId.systemDefault()).getYear());
        model.addAttribute("extrait", extrait);
        model.addAttribute("lignes", banque.lignesDe(id));
        return "compta/extrait";
    }

    /**
     * Ce qu'un nettoyage des doublons effacerait — avant de l'effacer.
     *
     * <p>Un ecran, et non un bouton qui agit tout de suite : effacer des lignes
     * de comptabilite est irreversible, et la seule facon de juger est de voir
     * lesquelles. L'ecran nomme aussi les extraits d'ou elles viennent, pour
     * que la question « faut-il emporter le fichier avec » se pose la, avec les
     * chiffres sous les yeux.</p>
     */
    @GetMapping("/livre/doublons")
    public String doublons(@RequestParam(value = "club", required = false) Long clubId,
                           @RequestParam(value = "annee", required = false) Integer annee,
                           Model model) {
        List<Club> clubs = clubsVisibles();
        if (clubs.isEmpty()) {
            return "compta/sans-club";
        }
        Club club = clubChoisi(clubs, clubId);
        int exercice = exerciceOuvert(club.getId(), annee);

        contexte(model, club, clubs, exercice);
        model.addAttribute("apercu", banque.apercuDesDoublons(club.getId(), exercice));

        // De quoi decider en connaissance de cause pour la remise a zero, qui
        // se trouve sur le meme ecran : combien de lignes, et combien portent le
        // versement de quelqu'un.
        var livre = comptabilite.livre(club.getId(), exercice);
        int cotisations = 0;
        for (var mouvement : livre) {
            if (mouvement.getPerson() != null) {
                cotisations++;
            }
        }
        model.addAttribute("totalDuLivre", livre.size());
        model.addAttribute("cotisationsDuLivre", cotisations);
        model.addAttribute("extraitsDeLExercice", banque.extraitsDeLExercice(club.getId(), exercice));
        return "compta/doublons";
    }

    /**
     * Efface tout le livre d'un exercice, et au choix les extraits avec.
     *
     * <p>Le mot a recopier est l'annee : on ne peut pas confirmer sans avoir lu
     * laquelle on efface. La garde est aussi cote serveur — le script qui
     * desactive le bouton rend le geste difficile, il ne le rend pas
     * impossible.</p>
     */
    @PostMapping("/livre/vider")
    public String viderLeLivre(@RequestParam(value = "club", required = false) Long clubId,
                               @RequestParam(value = "annee", required = false) Integer annee,
                               @RequestParam(value = "extraits", defaultValue = "false") boolean extraits,
                               @RequestParam(value = "confirmation", required = false) String confirmation,
                               RedirectAttributes redirect) {
        List<Club> clubs = clubsVisibles();
        if (clubs.isEmpty()) {
            return "redirect:/compta";
        }
        Club club = clubChoisi(clubs, clubId);
        int exercice = exercice(annee);
        String retour = "redirect:/compta/livre?club=" + club.getId() + "&annee=" + exercice;

        if (confirmation == null || !confirmation.trim().equals(String.valueOf(exercice))) {
            redirect.addFlashAttribute("error",
                    "Rien n'a été effacé : recopiez " + exercice + " pour confirmer.");
            return "redirect:/compta/livre/doublons?club=" + club.getId() + "&annee=" + exercice;
        }

        BankImportService.RemiseAZero bilan = banque.viderToutLeLivre(club.getId(), exercice, extraits);
        redirect.addFlashAttribute("info", "Livre de l'exercice " + exercice + " vidé : "
                + bilan.mouvements() + " mouvement(s) effacés"
                + (bilan.cotisations() == 0
                   ? ""
                   : ", dont " + bilan.cotisations() + " cotisation(s) rattachée(s) à un membre")
                + "."
                + (bilan.extraits() == 0
                   ? ""
                   : " " + bilan.extraits() + " extrait(s) et " + bilan.lignes()
                     + " ligne(s) bancaire(s) supprimés : les fichiers peuvent être réimportés.")
                + " Le solde d'ouverture n'a pas été touché.");
        return retour;
    }

    @PostMapping("/livre/doublons/effacer")
    public String effacerLesDoublons(@RequestParam(value = "club", required = false) Long clubId,
                                     @RequestParam(value = "annee", required = false) Integer annee,
                                     @RequestParam(value = "extraits", defaultValue = "false") boolean extraits,
                                     RedirectAttributes redirect) {
        List<Club> clubs = clubsVisibles();
        if (clubs.isEmpty()) {
            return "redirect:/compta";
        }
        Club club = clubChoisi(clubs, clubId);
        int exercice = exercice(annee);

        BankImportService.Nettoyage bilan = banque.dedoublonner(club.getId(), exercice, extraits);
        if (bilan.isRienFait()) {
            redirect.addFlashAttribute("info", "Aucun doublon trouvé sur l'exercice " + exercice + ".");
        } else {
            redirect.addFlashAttribute("info", bilan.doublons() + " doublon(s) effacé(s) sur l'exercice "
                    + exercice + "."
                    + (bilan.extraits() == 0
                       ? ""
                       : " " + bilan.extraits() + " extrait(s) supprimé(s) avec eux, emportant "
                         + bilan.mouvementsDesExtraits() + " mouvement(s) de plus : le fichier peut "
                         + "être réimporté."));
        }
        return "redirect:/compta/livre?club=" + club.getId() + "&annee=" + exercice;
    }

    /**
     * Vide un exercice : tous ses extraits, et ce qu'ils avaient inscrit au
     * livre. Protege par un mot a recopier — l'annee elle-meme, pour qu'on ne
     * puisse pas confirmer sans avoir lu laquelle on efface.
     */
    @PostMapping("/banque/vider")
    public String viderLExercice(@RequestParam(value = "club", required = false) Long clubId,
                                 @RequestParam(value = "annee", required = false) Integer annee,
                                 @RequestParam(value = "confirmation", required = false) String confirmation,
                                 RedirectAttributes redirect) {
        List<Club> clubs = clubsVisibles();
        if (clubs.isEmpty()) {
            return "redirect:/compta";
        }
        Club club = clubChoisi(clubs, clubId);
        int exercice = exercice(annee);
        String retour = "redirect:/compta/banque?club=" + club.getId() + "&annee=" + exercice;

        // La garde vit aussi cote serveur : le script qui desactive le bouton
        // rend le geste difficile, il ne le rend pas impossible.
        if (confirmation == null || !confirmation.trim().equals(String.valueOf(exercice))) {
            redirect.addFlashAttribute("error",
                    "Rien n'a été effacé : recopiez " + exercice + " pour confirmer.");
            return retour;
        }

        BankImportService.NettoyageExercice bilan = banque.viderLExercice(club.getId(), exercice);
        if (bilan.isVide()) {
            redirect.addFlashAttribute("info", "Aucun extrait à supprimer sur l'exercice " + exercice + ".");
            return retour;
        }
        redirect.addFlashAttribute("info", "Exercice " + exercice + " vidé : "
                + bilan.extraits() + " extrait(s), " + bilan.lignes() + " ligne(s) bancaire(s) et "
                + bilan.mouvements() + " mouvement(s) du livre effacés."
                + (bilan.lignesHorsExercice() == 0
                   ? ""
                   : " Attention : " + bilan.lignesHorsExercice() + " de ces lignes portaient une date "
                     + "hors de " + exercice + " — elles appartenaient à un extrait à cheval sur deux années.")
                + " Les saisies faites à la main n'ont pas été touchées.");
        return retour;
    }

    @PostMapping("/banque/extrait/{id}/supprimer")
    public String supprimerExtrait(@PathVariable Long id, RedirectAttributes redirect) {
        BankStatement extrait = banque.requireExtrait(id);
        Long clubId = extrait.getClub().getId();
        try {
            BankImportService.Suppression bilan = banque.supprimer(id);
            redirect.addFlashAttribute("info", "Extrait supprimé : " + bilan.lignes()
                    + " ligne(s) bancaire(s) et " + bilan.mouvementsEffaces()
                    + " mouvement(s) du livre effacés. Le fichier peut être réimporté "
                    + "sans créer de doublon.");
        } catch (BankImportService.ImportException e) {
            redirect.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/compta/banque?club=" + clubId;
    }

    // ------------------------------------------------------------- export

    /** L'exercice en classeur : etat annuel, livre, banque. */
    @GetMapping("/exercice.xlsx")
    public ResponseEntity<byte[]> classeur(@RequestParam(value = "club", required = false) Long clubId,
                                           @RequestParam(value = "annee", required = false) Integer annee) {
        List<Club> clubs = clubsVisibles();
        if (clubs.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Aucun club accessible");
        }
        Club club = clubChoisi(clubs, clubId);
        int exercice = exerciceOuvert(club.getId(), annee);

        byte[] fichier = export.classeur(club, exercice,
                comptabilite.livre(club.getId(), exercice),
                banque.lignes(club.getId(), exercice),
                ouvertures.soldes(club.getId(), exercice));

        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(
                        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        "attachment; filename=\"" + export.nomDeFichier(club, exercice) + "\"")
                .body(fichier);
    }

    /**
     * Les comptes de l'annee en classeur : la meme feuille que /comptes, cote
     * a cote — pas l'etat legal par rubrique, qui a son propre bouton et son
     * propre classeur juste au-dessus.
     */
    @GetMapping("/comptes.xlsx")
    public ResponseEntity<byte[]> comptesClasseur(@RequestParam(value = "club", required = false) Long clubId,
                                                  @RequestParam(value = "annee", required = false) Integer annee) {
        List<Club> clubs = clubsVisibles();
        if (clubs.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Aucun club accessible");
        }
        Club club = clubChoisi(clubs, clubId);
        int exercice = exerciceOuvert(club.getId(), annee);

        var mouvements = comptabilite.livre(club.getId(), exercice);
        var recettes = comptabilite.parLibelle(mouvements, fr.clubsportif.presences.domain.CashDirection.RECETTE);
        var depenses = comptabilite.parLibelle(mouvements, fr.clubsportif.presences.domain.CashDirection.DEPENSE);
        var totaux = comptabilite.totaux(mouvements);
        var soldes = ouvertures.soldes(club.getId(), exercice);

        byte[] fichier = export.classeurComptes(club, exercice, recettes, depenses, totaux, soldes);

        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(
                        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        "attachment; filename=\"" + export.nomDeFichierComptes(club, exercice) + "\"")
                .body(fichier);
    }

    /**
     * La feuille de l'exercice : ce qui s'imprime, et ce qui se depose.
     *
     * <h2>Deux pages, et rien de plus</h2>
     * Une page de garde, puis le tableau. Le tableau reprend la disposition du
     * cahier que le club tenait a la main — recettes a gauche, depenses a
     * droite, les deux colonnes tombant sur le meme total general — mais il
     * est nourri des <strong>rubriques legales</strong> et de leur detail, et
     * non de simples libelles : c'est cette feuille-la qui se depose.
     *
     * <p>Le livre ligne a ligne suivait autrefois le tableau sur une nouvelle
     * page. Il n'y est plus : il reste dans l'onglet Livre et dans l'export
     * {@code .xlsx}. Une feuille de comptes annuels n'a pas a porter les
     * quelques centaines de mouvements dont elle est faite.</p>
     */
    @GetMapping("/exercice/imprimer")
    public String imprimer(@RequestParam(value = "club", required = false) Long clubId,
                           @RequestParam(value = "annee", required = false) Integer annee,
                           Model model) {

        List<Club> clubs = clubsVisibles();
        if (clubs.isEmpty()) {
            return "compta/sans-club";
        }
        Club club = clubChoisi(clubs, clubId);
        int exercice = exerciceOuvert(club.getId(), annee);

        var mouvements = comptabilite.livre(club.getId(), exercice);

        contexte(model, club, clubs, exercice);
        model.addAttribute("totaux", comptabilite.totaux(mouvements));
        // Rubriques legales AVEC leur detail : la rubrique porte le total qu'on
        // depose, les sous-lignes disent de quoi il est fait.
        var recettes = comptabilite.parRubriqueDetaillee(mouvements,
                fr.clubsportif.presences.domain.CashDirection.RECETTE);
        var depenses = comptabilite.parRubriqueDetaillee(mouvements,
                fr.clubsportif.presences.domain.CashDirection.DEPENSE);
        model.addAttribute("recettes", recettes);
        model.addAttribute("depenses", depenses);
        model.addAttribute("densite", densiteDeLaFeuille(recettes, depenses));
        var soldes = ouvertures.soldes(club.getId(), exercice);
        model.addAttribute("soldes", soldes);

        // Le total general, identique des deux cotes du resume — et ce n'est
        // pas une coincidence heureuse : a gauche recettes + disponible au 1er
        // janvier, a droite depenses + disponible au 31 decembre, et la cloture
        // vaut l'ouverture augmentee des mouvements. Les deux colonnes tombent
        // donc sur le meme nombre par construction. Une seule valeur est
        // calculee : en calculer deux inviterait a se demander pourquoi elles
        // different le jour ou un arrondi s'y glisserait.
        long totalGeneral = comptabilite.totaux(mouvements).recettes() + soldes.ouvertureTotal();
        model.addAttribute("totalGeneral",
                fr.clubsportif.presences.domain.CashEntry.format(totalGeneral));
        return "compta/exercice";
    }

    /**
     * Les comptes de l'annee, dans la presentation du club.
     *
     * <h2>Une lecture, pas un document</h2>
     * « Exercice » porte le document : page de garde, rubriques legales,
     * resume — c'est lui qui s'imprime et qui s'exporte. Cet ecran-ci ne rend
     * que la <em>lecture par libelle</em> : une ligne par libelle plutot que
     * par rubrique, ce qui repond a « combien le souper club a-t-il rapporte
     * cette annee » sans passer par le livre entier.
     *
     * <p>Les deux additionnent le meme livre et ne peuvent pas diverger : la
     * seule difference est le regroupement. Cet ecran n'a donc plus de bouton
     * d'impression ni d'export — deux documents pour la meme annee, c'est un
     * de trop, et c'est celui qui ne se depose pas qui part.</p>
     */
    @GetMapping("/comptes")
    public String comptes(@RequestParam(value = "club", required = false) Long clubId,
                          @RequestParam(value = "annee", required = false) Integer annee,
                          Model model) {

        List<Club> clubs = clubsVisibles();
        if (clubs.isEmpty()) {
            return "compta/sans-club";
        }
        Club club = clubChoisi(clubs, clubId);
        int exercice = exerciceOuvert(club.getId(), annee);

        var mouvements = comptabilite.livre(club.getId(), exercice);

        contexte(model, club, clubs, exercice);
        model.addAttribute("recettes", comptabilite.parLibelle(mouvements,
                fr.clubsportif.presences.domain.CashDirection.RECETTE));
        model.addAttribute("depenses", comptabilite.parLibelle(mouvements,
                fr.clubsportif.presences.domain.CashDirection.DEPENSE));
        model.addAttribute("totaux", comptabilite.totaux(mouvements));
        model.addAttribute("soldes", ouvertures.soldes(club.getId(), exercice));
        model.addAttribute("aClasser", comptabilite.aClasser(club.getId(), exercice));
        model.addAttribute("editeLe", LocalDate.now());

        // Le total general, identique des deux cotes — et ce n'est pas une
        // coincidence heureuse : a gauche recettes + disponible au 1er janvier,
        // a droite depenses + disponible au 31 decembre, et la cloture vaut
        // l'ouverture augmentee des mouvements. Les deux colonnes tombent donc
        // sur le meme nombre par construction. Une seule valeur est calculee :
        // en calculer deux inviterait a se demander pourquoi elles different le
        // jour ou un arrondi s'y glisserait.
        var soldes = ouvertures.soldes(club.getId(), exercice);
        long totalGeneral = comptabilite.totaux(mouvements).recettes() + soldes.ouvertureTotal();
        model.addAttribute("totalGeneral",
                fr.clubsportif.presences.domain.CashEntry.format(totalGeneral));
        return "compta/comptes";
    }

    // ---------------------------------------------------------- parametres

    /**
     * Les reglages de la comptabilite, rassembles sur un ecran.
     *
     * <h2>Pourquoi un onglet plutot que des panneaux disperses</h2>
     * La page de garde s'editait depuis l'ecran Comptes, le solde d'ouverture
     * avait son ecran propre atteint depuis le tableau de bord, le compte du
     * club se saisissait dans l'administration et les colonnes CSV au milieu
     * du formulaire d'import. Chacun etait pose la ou il servait, ce qui est
     * defendable un par un et intenable a quatre : on cherchait un reglage a
     * l'endroit ou l'on se souvenait de l'avoir vu.
     *
     * <p>Les ecrans d'origine restent en place quand ils portent autre chose
     * que le reglage — {@code /compta/ouverture} garde son detail banque /
     * caisse et sa comparaison avec l'exercice precedent, l'ecran Banque garde
     * le depot de fichier sans lequel aucune colonne ne peut etre designee.
     * Cet onglet ne les remplace pas, il rassemble ce qui se regle.</p>
     */
    @GetMapping("/parametres")
    public String parametres(@RequestParam(value = "club", required = false) Long clubId,
                             @RequestParam(value = "annee", required = false) Integer annee,
                             Model model) {

        List<Club> clubs = clubsVisibles();
        if (clubs.isEmpty()) {
            return "compta/sans-club";
        }
        Club club = clubChoisi(clubs, clubId);
        int exercice = exerciceOuvert(club.getId(), annee);

        contexte(model, club, clubs, exercice);
        model.addAttribute("pageGardeForm",
                fr.clubsportif.presences.web.form.ComptesPageGardeForm.of(club, exercice));
        model.addAttribute("ouverture", ouvertures.pour(club.getId(), exercice));
        model.addAttribute("soldes", ouvertures.soldes(club.getId(), exercice));

        // L'ecart avec la cloture precedente : toujours pose, meme null, parce
        // que le gabarit le compare dans une operation et qu'un attribut absent
        // n'y vaut pas « null » mais une erreur 500.
        Long ecart = ouvertures.ecartAvecLExercicePrecedent(club.getId(), exercice);
        model.addAttribute("ecartOuverture", ecart);
        model.addAttribute("ecartOuvertureLabel", ecart == null
                ? null : fr.clubsportif.presences.domain.Montants.format(Math.abs(ecart)));

        model.addAttribute("reglages", banque.reglages(club.getId()));
        return "compta/parametres";
    }

    /**
     * Enregistre la personnalisation de la page de garde.
     *
     * <h2>Le numero d'entreprise n'y est pas</h2>
     * Il reste une donnee d'identification tenue sur la fiche du club — le
     * formulaire ne fait que la relire pour l'afficher, avec un lien vers la
     * fiche pour la modifier. {@link ClubService} verifie l'acces au club
     * vise, exactement comme pour une modification depuis l'administration.
     */
    @PostMapping("/parametres/page-garde")
    public String enregistrerPageGarde(
            @ModelAttribute("pageGardeForm") fr.clubsportif.presences.web.form.ComptesPageGardeForm form,
            RedirectAttributes redirect) {
        clubService.updateComptesPageGarde(form);
        redirect.addFlashAttribute("info", "Page de garde mise à jour.");
        return "redirect:/compta/parametres?club=" + form.getClubId() + "&annee=" + form.getAnnee();
    }

    /**
     * Le compte du club — celui qui dit, sur un extrait, quelle ligne est le
     * club. Il se saisit aussi depuis la fiche du club ; les deux chemins
     * passent par la meme verification de forme, pour qu'un IBAN accepte d'un
     * cote ne soit pas refuse de l'autre.
     */
    @PostMapping("/parametres/banque")
    public String enregistrerBanqueDuClub(@RequestParam("club") Long clubId,
                                          @RequestParam("annee") Integer annee,
                                          @RequestParam(value = "iban", required = false) String iban,
                                          @RequestParam(value = "bankName", required = false) String bankName,
                                          RedirectAttributes redirect) {
        int exercice = exercice(annee);
        try {
            clubService.updateComptaBanque(clubId, iban, bankName);
            redirect.addFlashAttribute("info", "Compte bancaire du club enregistré.");
        } catch (ResponseStatusException e) {
            // Un IBAN mal forme se dit sur l'ecran, avec le champ encore sous
            // les yeux. Un refus d'acces, lui, reste un refus d'acces : le
            // transformer en message rouge ferait croire a une faute de frappe.
            if (e.getStatusCode().value() != HttpStatus.BAD_REQUEST.value()) {
                throw e;
            }
            redirect.addFlashAttribute("error", e.getReason());
        }
        return "redirect:/compta/parametres?club=" + clubId + "&annee=" + exercice;
    }

    /**
     * La classe de densite de la feuille imprimee, selon le volume de
     * l'exercice.
     *
     * <h2>Pourquoi compter ici plutot que mesurer dans le navigateur</h2>
     * Une annee a quinze lignes et une annee a soixante ne tiennent pas dans
     * la meme typographie, et le club voulait que « tout rentre » sans avoir a
     * y penser. Mesurer la hauteur reelle cote client puis reduire jusqu'a ce
     * que cela tienne serait plus precis — et bien plus fragile : la mise en
     * page d'impression n'est pas celle de l'ecran, la mesure devrait donc se
     * faire pendant l'impression, or l'apercu du navigateur ne declenche pas
     * toujours les evenements sur lesquels on s'appuierait, et le resultat
     * dependrait de JavaScript pour un document comptable.
     *
     * <p>Compter les lignes rendues donne le meme resultat a chaque tirage,
     * sur n'importe quel poste. C'est la colonne <strong>la plus
     * chargee</strong> qui decide : les deux sont cote a cote, c'est la plus
     * longue qui fixe la hauteur de la feuille.</p>
     *
     * <p>Les seuils sont regles pour une A4 a marges de 12 mm, resume et
     * cadre du resultat compris. Au-dela du second, la feuille passera sur une
     * seconde page plutot que de devenir illisible : reduire encore ne
     * rendrait service a personne.</p>
     */
    private String densiteDeLaFeuille(List<CashBookService.Rubrique> recettes,
                                      List<CashBookService.Rubrique> depenses) {
        int lignes = Math.max(compterLesLignes(recettes), compterLesLignes(depenses));
        if (lignes > 36) {
            return "feuille-tres-dense";
        }
        if (lignes > 28) {
            return "feuille-dense";
        }
        return "";
    }

    /** Une ligne par rubrique, plus une par sous-ligne : ce qui sera imprime. */
    private int compterLesLignes(List<CashBookService.Rubrique> rubriques) {
        int lignes = rubriques.size();
        for (CashBookService.Rubrique rubrique : rubriques) {
            lignes += rubrique.details().size();
        }
        return lignes;
    }

    /**
     * Les donnees de l'organisation reprises en tete de chaque convention de
     * volontariat. Huit champs, tous facultatifs : ce qui manque disparait de
     * la convention plutot que d'y laisser une ligne vide.
     */
    @PostMapping("/parametres/convention")
    public String enregistrerConvention(@RequestParam("club") Long clubId,
                                        @RequestParam("annee") Integer annee,
                                        @RequestParam(value = "siege", required = false) String siege,
                                        @RequestParam(value = "telephone", required = false) String telephone,
                                        @RequestParam(value = "statut", required = false) String statut,
                                        @RequestParam(value = "but", required = false) String but,
                                        @RequestParam(value = "activite", required = false) String activite,
                                        @RequestParam(value = "lieu", required = false) String lieu,
                                        @RequestParam(value = "assureur", required = false) String assureur,
                                        @RequestParam(value = "police", required = false) String police,
                                        RedirectAttributes redirect) {
        int exercice = exercice(annee);
        clubService.updateConvention(clubId, siege, telephone, statut, but, activite, lieu,
                assureur, police);
        redirect.addFlashAttribute("info", "Convention de volontariat mise à jour.");
        return "redirect:/compta/parametres?club=" + clubId + "&annee=" + exercice;
    }

    // -------------------------------------------------------------- outils

    private void contexte(Model model, Club club, List<Club> clubs, int annee) {
        model.addAttribute("club", club);
        model.addAttribute("clubs", clubs);
        model.addAttribute("plusieursClubs", clubs.size() > 1);
        model.addAttribute("annee", annee);
        model.addAttribute("annees", exercices());
    }

    private List<Club> clubsVisibles() {
        List<Club> visibles = new ArrayList<>();
        for (Club club : clubService.allClubs()) {
            if (guard.canAccessClub(club.getId())) {
                visibles.add(club);
            }
        }
        return visibles;
    }

    private Club clubChoisi(List<Club> clubs, Long demande) {
        if (demande != null) {
            for (Club club : clubs) {
                if (demande.equals(club.getId())) {
                    return club;
                }
            }
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Ce club ne vous est pas accessible");
        }
        Long actif = currentUser.requirePrincipal().getClubId();
        for (Club club : clubs) {
            if (club.getId().equals(actif)) {
                return club;
            }
        }
        return clubs.get(0);
    }

    /**
     * L'exercice a ouvrir : celui demande, ou — quand rien n'est demande et que
     * l'annee civile en cours est vide — le dernier qui porte des mouvements.
     *
     * <h2>Pourquoi cette regle devait aussi vivre ici</h2>
     * Le livre et le tableau de bord l'appliquaient deja ; l'etat annuel, les
     * comptes et le nettoyage, non. Ils ouvraient donc sur l'annee civile, et
     * le livre sur la derniere annee qui porte quelque chose. Resultat :
     * l'utilisateur reclasse un mouvement dans le livre de 2025, clique sur
     * Exercice, et voit 2026 — vide. Ses corrections ont l'air de ne pas avoir
     * ete prises, alors qu'elles sont bien la, une annee plus loin.
     *
     * <p>Rien n'etait perdu et rien n'etait cache : deux ecrans du meme module
     * repondaient simplement deux annees differentes, ce qui est la facon la
     * plus sure de faire douter quelqu'un de ses propres donnees.</p>
     *
     * <p>Reserve aux ecrans qui <em>affichent</em>. Les actions qui effacent
     * gardent {@link #exercice(Integer)} : leur formulaire transmet toujours
     * l'annee, et un repli silencieux sur une autre annee ferait porter une
     * suppression sur un exercice que personne n'a designe.</p>
     */
    private int exerciceOuvert(Long clubId, Integer annee) {
        int exercice = exercice(annee);
        if (annee != null) {
            return exercice;
        }
        int dernier = comptabilite.dernierExercice(clubId);
        if (dernier > 0 && dernier != exercice && comptabilite.livre(clubId, exercice).isEmpty()) {
            return dernier;
        }
        return exercice;
    }

    private int exercice(Integer annee) {
        int courante = LocalDate.now().getYear();
        if (annee == null || annee < courante - 20 || annee > courante + 1) {
            return courante;
        }
        return annee;
    }

    private List<Integer> exercices() {
        List<Integer> annees = new ArrayList<>();
        int courante = LocalDate.now().getYear();
        for (int a = courante; a >= courante - 5; a--) {
            annees.add(a);
        }
        return annees;
    }
}
