package fr.clubsportif.presences.web;

import fr.clubsportif.presences.domain.CashCategory;
import fr.clubsportif.presences.domain.CashDirection;
import fr.clubsportif.presences.domain.CashDocument;
import fr.clubsportif.presences.domain.CashEntry;
import fr.clubsportif.presences.domain.Club;
import fr.clubsportif.presences.domain.PaymentMethod;
import fr.clubsportif.presences.security.AccessGuard;
import fr.clubsportif.presences.security.CurrentUser;
import fr.clubsportif.presences.service.CashBookService;
import fr.clubsportif.presences.service.BankImportService;
import fr.clubsportif.presences.service.CashDocumentService;
import fr.clubsportif.presences.service.DocumentScanService;
import fr.clubsportif.presences.service.ClubService;
import fr.clubsportif.presences.service.ModuleService;
import fr.clubsportif.presences.service.OpeningBalanceService;
import fr.clubsportif.presences.service.PlanComptableService;
import fr.clubsportif.presences.web.form.CashEntryForm;
import jakarta.validation.Valid;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.time.Duration;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * La comptabilite d'un club : le livre des recettes et depenses.
 *
 * <h2>Le club se choisit ici, pas dans l'URL</h2>
 * Chaque ecran resout d'abord le club — celui demande s'il est accessible, le
 * club actif sinon — puis n'interroge la base que sur celui-la. Un identifiant
 * glisse dans l'adresse ne donne donc rien de plus que ce que la personne peut
 * deja voir : {@link AccessGuard#requireClubAccess} le refuse avant toute
 * lecture.
 *
 * <h2>Pourquoi la suppression existe</h2>
 * Un livre ne se rature pas, dit la tradition. Mais un club de trente membres
 * saisit ses lignes a la main, et une ligne saisie deux fois doit pouvoir
 * partir : la refuser aurait fait naitre l'usage de la « ligne d'annulation a
 * zero », plus difficile a lire qu'une correction franche. La suppression reste
 * reservee aux gerants du club, comme la saisie.
 */
@Controller
@RequestMapping("/compta")
public class ComptaController {

    private final CashBookService comptabilite;
    private final ClubService clubService;
    private final CurrentUser currentUser;
    private final AccessGuard guard;
    private final ModuleService modules;
    private final CashDocumentService pieces;
    private final DocumentScanService lecture;
    private final BankImportService banque;
    private final OpeningBalanceService ouvertures;
    private final PlanComptableService planComptable;

    public ComptaController(CashBookService comptabilite,
                            ClubService clubService,
                            CurrentUser currentUser,
                            AccessGuard guard,
                            ModuleService modules,
                            CashDocumentService pieces,
                            DocumentScanService lecture,
                            BankImportService banque,
                            OpeningBalanceService ouvertures,
                            PlanComptableService planComptable) {
        this.comptabilite = comptabilite;
        this.clubService = clubService;
        this.currentUser = currentUser;
        this.guard = guard;
        this.modules = modules;
        this.pieces = pieces;
        this.lecture = lecture;
        this.banque = banque;
        this.ouvertures = ouvertures;
        this.planComptable = planComptable;
    }

    // ------------------------------------------------------------- accueil

    @GetMapping
    public String accueil(@RequestParam(value = "club", required = false) Long clubId,
                          @RequestParam(value = "annee", required = false) Integer annee,
                          Model model) {

        List<Club> clubs = clubsVisibles();
        if (clubs.isEmpty()) {
            return "compta/sans-club";
        }
        Club club = clubChoisi(clubs, clubId);
        int exercice = exerciceOuvert(club.getId(), annee);

        List<CashEntry> mouvements = comptabilite.livre(club.getId(), exercice);
        List<CashEntry> derniers = derniers(mouvements, 8);

        model.addAttribute("club", club);
        model.addAttribute("clubs", clubs);
        model.addAttribute("plusieursClubs", clubs.size() > 1);
        model.addAttribute("annee", exercice);
        model.addAttribute("annees", exercices());
        model.addAttribute("totaux", comptabilite.totaux(mouvements));
        model.addAttribute("recettes", comptabilite.parRubrique(mouvements, CashDirection.RECETTE));
        model.addAttribute("depenses", comptabilite.parRubrique(mouvements, CashDirection.DEPENSE));
        model.addAttribute("nombre", mouvements.size());
        model.addAttribute("aClasser", comptabilite.aClasser(club.getId(), exercice));
        model.addAttribute("exerciceRedirige", exercice != exercice(annee));
        model.addAttribute("derniers", derniers);

        // Ouverture, mouvements, cloture. Sans l'ouverture, « Ou est l'argent »
        // affichait une VARIATION en la faisant passer pour un solde.
        model.addAttribute("soldes", ouvertures.soldes(club.getId(), exercice));
        model.addAttribute("ecartOuverture",
                ouvertures.ecartAvecLExercicePrecedent(club.getId(), exercice));
        return "compta/accueil";
    }

    // --------------------------------------------------------------- livre

    /**
     * Le livre de l'exercice, entier ou reduit aux mouvements a classer.
     *
     * <p>Les totaux affiches restent ceux de l'exercice <strong>entier</strong>,
     * meme quand la liste est filtree : le filtre sert a travailler, pas a
     * changer les comptes. Un total qui suivrait le filtre serait un chiffre
     * faux affiche a la place du vrai.</p>
     */
    @GetMapping("/livre")
    public String livre(@RequestParam(value = "club", required = false) Long clubId,
                        @RequestParam(value = "annee", required = false) Integer annee,
                        @RequestParam(value = "filtre", required = false) String filtre,
                        Model model) {

        List<Club> clubs = clubsVisibles();
        if (clubs.isEmpty()) {
            return "compta/sans-club";
        }
        Club club = clubChoisi(clubs, clubId);
        int exercice = exerciceOuvert(club.getId(), annee);

        List<CashEntry> mouvements = comptabilite.livre(club.getId(), exercice);
        boolean aClasserSeulement = "a-classer".equals(filtre);
        List<CashEntry> affiches = aClasserSeulement
                ? mouvements.stream().filter(CashEntry::isToClassify).toList()
                : mouvements;

        model.addAttribute("club", club);
        model.addAttribute("clubs", clubs);
        model.addAttribute("plusieursClubs", clubs.size() > 1);
        model.addAttribute("annee", exercice);
        model.addAttribute("annees", exercices());
        model.addAttribute("mouvements", affiches);
        // Totaux et compteur sur le livre complet, jamais sur la liste filtree.
        model.addAttribute("totaux", comptabilite.totaux(mouvements));
        model.addAttribute("aClasser", comptabilite.aClasser(club.getId(), exercice));
        model.addAttribute("filtreAClasser", aClasserSeulement);
        model.addAttribute("exerciceRedirige", exercice != exercice(annee));
        model.addAttribute("avecPiece", pieces.avecPiece(club.getId(), exercice));
        return "compta/livre";
    }

    // ------------------------------------------------- solde d'ouverture

    /**
     * La saisie du solde au 1er janvier.
     *
     * <p>Sur son propre ecran, et non dans un coin du tableau de bord : c'est un
     * geste rare — une fois par an — et lourd de consequence, puisque tous les
     * soldes affiches en decoulent.</p>
     */
    @GetMapping("/ouverture")
    public String ouverture(@RequestParam(value = "club", required = false) Long clubId,
                            @RequestParam(value = "annee", required = false) Integer annee,
                            Model model) {

        List<Club> clubs = clubsVisibles();
        if (clubs.isEmpty()) {
            return "compta/sans-club";
        }
        Club club = clubChoisi(clubs, clubId);
        int exercice = exercice(annee);

        model.addAttribute("club", club);
        model.addAttribute("clubs", clubs);
        model.addAttribute("plusieursClubs", clubs.size() > 1);
        model.addAttribute("annee", exercice);
        model.addAttribute("annees", exercices());
        model.addAttribute("ouverture", ouvertures.pour(club.getId(), exercice));
        model.addAttribute("soldes", ouvertures.soldes(club.getId(), exercice));
        model.addAttribute("soldesPrecedents", ouvertures.soldes(club.getId(), exercice - 1));
        Long ecart = ouvertures.ecartAvecLExercicePrecedent(club.getId(), exercice);
        model.addAttribute("ecartOuverture", ecart);
        // Le montant est mis en forme ici : une expression de calcul dans le
        // gabarit est le genre de chose qui tombe en 500 sans prevenir.
        model.addAttribute("ecartOuvertureLabel", ecart == null
                ? null : fr.clubsportif.presences.domain.Montants.format(Math.abs(ecart)));
        return "compta/ouverture";
    }

    @PostMapping("/ouverture")
    public String enregistrerOuverture(@RequestParam("club") Long clubId,
                                       @RequestParam("annee") Integer annee,
                                       @RequestParam("banque") String montantBanque,
                                       @RequestParam("caisse") String montantCaisse,
                                       @RequestParam(value = "note", required = false) String note,
                                       @RequestParam(value = "retour", required = false) String retour,
                                       RedirectAttributes redirect) {
        int exercice = exercice(annee);
        try {
            ouvertures.enregistrer(clubId, exercice,
                    fr.clubsportif.presences.domain.Montants.centimes(montantBanque),
                    fr.clubsportif.presences.domain.Montants.centimes(montantCaisse),
                    note, currentUser.requireMonitor());
            redirect.addFlashAttribute("info",
                    "Solde d'ouverture du 1er janvier " + exercice + " enregistré.");
        } catch (IllegalArgumentException e) {
            redirect.addFlashAttribute("error", e.getMessage());
        }
        return retourOuverture(retour, clubId, exercice);
    }

    @PostMapping("/ouverture/reprendre")
    public String reprendreCloture(@RequestParam("club") Long clubId,
                                   @RequestParam("annee") Integer annee,
                                   @RequestParam(value = "retour", required = false) String retour,
                                   RedirectAttributes redirect) {
        int exercice = exercice(annee);
        try {
            ouvertures.reprendreLaCloture(clubId, exercice, currentUser.requireMonitor());
            redirect.addFlashAttribute("info",
                    "Clôture de l'exercice " + (exercice - 1) + " reprise en ouverture "
                            + exercice + ".");
        } catch (IllegalArgumentException e) {
            redirect.addFlashAttribute("error", e.getMessage());
        }
        return retourOuverture(retour, clubId, exercice);
    }

    @PostMapping("/ouverture/supprimer")
    public String supprimerOuverture(@RequestParam("club") Long clubId,
                                     @RequestParam("annee") Integer annee,
                                     @RequestParam(value = "retour", required = false) String retour,
                                     RedirectAttributes redirect) {
        int exercice = exercice(annee);
        ouvertures.supprimer(clubId, exercice);
        redirect.addFlashAttribute("info",
                "Solde d'ouverture supprimé. Les soldes affichés redeviennent des mouvements.");
        return retourOuverture(retour, clubId, exercice);
    }

    /**
     * Ou revenir apres avoir touche au solde d'ouverture.
     *
     * <p>Le meme formulaire vit a deux endroits : sur son ecran dedie, qui
     * porte en plus le detail banque / caisse et l'exercice precedent, et dans
     * l'onglet Parametre, qui rassemble les reglages. Renvoyer toujours sur
     * l'ecran dedie ferait sortir de l'onglet sans que personne ne l'ait
     * demande — et l'on croirait avoir perdu les autres reglages.</p>
     */
    private String retourOuverture(String retour, Long clubId, int exercice) {
        String ecran = "parametres".equals(retour) ? "parametres" : "ouverture";
        return "redirect:/compta/" + ecran + "?club=" + clubId + "&annee=" + exercice;
    }

    // ------------------------------------------------------------ saisie

    /**
     * Le formulaire d'un nouveau mouvement.
     *
     * <p>Avec {@code ligne}, il arrive pre-rempli depuis une ligne d'extrait
     * bancaire : date, sens, montant, contrepartie, communication. C'est le
     * chemin le plus court entre « la banque dit que j'ai paye 45 EUR a
     * l'assurance » et une ligne de livre — et l'enregistrement rapproche les
     * deux, sans second geste.</p>
     */
    @GetMapping("/livre/nouveau")
    public String nouveau(@RequestParam(value = "club", required = false) Long clubId,
                          @RequestParam(value = "sens", required = false) String sens,
                          @RequestParam(value = "ligne", required = false) Long ligneId,
                          Model model) {

        List<Club> clubs = clubsVisibles();
        if (clubs.isEmpty()) {
            return "compta/sans-club";
        }

        CashEntryForm form = new CashEntryForm();
        fr.clubsportif.presences.domain.BankTransaction ligne =
                ligneId == null ? null : banque.requireLigne(ligneId);

        Club club = ligne != null ? ligne.getClub() : clubChoisi(clubs, clubId);
        form.setClubId(club.getId());

        if (ligne != null) {
            // Le sens vient du signe de la banque, jamais d'un choix par
            // defaut : c'est elle qui sait si l'argent est entre ou sorti.
            form.setDirection(ligne.isCredit() ? CashDirection.RECETTE : CashDirection.DEPENSE);
            form.setEntryDate(ligne.getValueDate());
            form.setAmount(ligne.getAmountLabel());
            form.setCounterpartyName(ligne.getCounterpartyName());
            form.setCounterpartyIban(ligne.getCounterpartyIban());
            form.setStructuredReference(ligne.getStructuredReference());
            form.setBankLineId(ligne.getId());
            // Le libelle est propose, pas impose : la communication d'un
            // virement dit rarement ce qui a ete achete.
            form.setLabel(ligne.getCommunication() != null
                    ? ligne.getCommunication()
                    : ligne.getCounterpartyName());
        } else {
            form.setDirection("RECETTE".equals(sens) ? CashDirection.RECETTE : CashDirection.DEPENSE);
            form.setEntryDate(LocalDate.now());
        }

        model.addAttribute("form", form);
        model.addAttribute("ligneBancaire", ligne);
        preparer(model, club, clubs, null);
        return "compta/mouvement-formulaire";
    }

    @GetMapping("/livre/{id}/modifier")
    public String modifier(@PathVariable Long id, Model model) {
        CashEntry entry = comptabilite.require(id);
        model.addAttribute("form", CashEntryForm.of(entry));
        preparer(model, entry.getClub(), clubsVisibles(), entry);
        return "compta/mouvement-formulaire";
    }

    /**
     * Inscrit ou corrige un mouvement.
     *
     * <p>Le parametre {@code module} permet d'enchainer sur une bascule : on
     * enregistre ce qu'on avait commence, puis on change de cote. Si le
     * mouvement est <strong>incomplet</strong>, la bascule n'a pas lieu et la
     * page revient avec ses erreurs — un mouvement sans libelle ni montant
     * n'existe pas, et le retenir a moitie serait pire que de le perdre. Le
     * champ garde alors le module demande, pour que le bouton d'enregistrement
     * bascule une fois la saisie complete.</p>
     */
    @PostMapping("/livre")
    public String enregistrer(@Valid @ModelAttribute("form") CashEntryForm form,
                              BindingResult binding,
                              @RequestParam(value = "piece", required = false) MultipartFile piece,
                              @RequestParam(value = "module", required = false) String module,
                              jakarta.servlet.http.HttpServletRequest request,
                              Model model,
                              RedirectAttributes redirect) {

        // La piece est lue et validee AVANT toute ecriture. L'ordre inverse
        // laissait une ligne inscrite au livre et une piece refusee, la
        // personne croyant avoir tout enregistre.
        CashDocumentService.Contenu contenu = null;
        try {
            contenu = pieces.lire(piece);
        } catch (CashDocumentService.InvalidDocumentException e) {
            binding.reject("piece", e.getMessage());
        }

        // Le montant est un texte : sa validite ne se dit pas en annotation.
        if (form.centimes() < 0) {
            binding.rejectValue("amount", "invalide",
                    "Montant invalide. Écrivez-le comme sur la pièce : 12,50");
        }
        CashCategory rubrique = CashCategory.parse(form.getCategory());
        if (rubrique != null && form.getDirection() != null && rubrique.getDirection() != form.getDirection()) {
            binding.rejectValue("category", "sens",
                    "Cette rubrique n'existe pas dans ce sens.");
        }

        if (binding.hasErrors()) {
            List<Club> clubs = clubsVisibles();
            Club club = clubChoisi(clubs, form.getClubId());
            preparer(model, club, clubs, form.getId() == null ? null : comptabilite.require(form.getId()));
            model.addAttribute("moduleEnAttente", module);
            return "compta/mouvement-formulaire";
        }

        var auteur = currentUser.requireMonitor();
        CashEntry entry = comptabilite.enregistrer(form, auteur);

        // La piece s'attache apres : elle a besoin de l'identifiant du
        // mouvement, qui n'existe qu'une fois la ligne ecrite. Ses octets, eux,
        // etaient deja valides plus haut.
        CashDocument attachee = pieces.attacher(entry, contenu,
                piece == null ? null : piece.getOriginalFilename(), auteur);

        redirect.addFlashAttribute("info", (form.getId() == null
                ? "Mouvement inscrit au livre."
                : "Mouvement corrigé.")
                + (attachee == null ? "" : " Pièce jointe : " + attachee.getFileName() + "."));

        // La ligne bancaire d'origine se rattache ici : le livre se remplit et
        // la banque se pointe du meme geste.
        if (form.getBankLineId() != null) {
            banque.rapprocher(form.getBankLineId(), entry, auteur);
        }

        String ailleurs = modules.basculerSiDemande(module, request);
        if (ailleurs != null) {
            return "redirect:" + ailleurs;
        }
        return "redirect:/compta/livre?club=" + entry.getClub().getId()
                + "&annee=" + entry.getEntryDate().getYear();
    }

    /**
     * Sert une piece justificative.
     *
     * <p>Ouverte <em>dans</em> le navigateur plutot que telechargee : on
     * regarde une facture pour verifier un montant, on ne la range pas dans ses
     * telechargements. Le nom d'origine accompagne quand meme la reponse, pour
     * l'enregistrement volontaire.</p>
     *
     * <p>L'acces est verifie dans {@code CashDocumentService.require} : la
     * garde vit a la seule porte vers les octets.</p>
     */
    @GetMapping("/piece/{documentId}")
    public ResponseEntity<byte[]> piece(@PathVariable Long documentId) {
        CashDocument document = pieces.require(documentId);
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(document.getContentType()))
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        "inline; filename=\"" + document.getFileName().replace("\"", "") + "\"")
                // Une piece ne change jamais : elle se remplace, sous un autre
                // identifiant. Le cache peut donc etre long, et prive — c'est
                // une facture, pas une ressource publique.
                .cacheControl(CacheControl.maxAge(Duration.ofDays(30)).cachePrivate())
                .body(document.getContent());
    }

    /**
     * Lit une piece et propose une saisie, <strong>sans rien enregistrer</strong>.
     *
     * <h2>Pourquoi le fichier monte deux fois</h2>
     * Une fois pour la lecture, une fois avec le formulaire a l'enregistrement.
     * L'alternative — stocker la piece des la lecture — aurait cree des pieces
     * orphelines a chaque lecture abandonnee, et un menage a ecrire pour les
     * ramasser. Deux montees d'un fichier de quelques centaines de kilooctets
     * coutent moins qu'un ramasse-miettes a maintenir.
     *
     * <h2>Elle propose, elle ne decide pas</h2>
     * La reponse remplit des champs a l'ecran. C'est la personne qui relit et
     * qui enregistre — une facture mal lue et acceptee en silence se
     * decouvrirait au controle, un an plus tard.
     */
    @PostMapping("/piece/lecture")
    @org.springframework.web.bind.annotation.ResponseBody
    public ResponseEntity<?> lirePiece(@RequestParam("piece") MultipartFile piece) {
        if (!lecture.isEnabled()) {
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                    .body(java.util.Map.of("erreur", "La lecture automatique n'est pas configurée sur ce serveur."));
        }
        try {
            CashDocumentService.Contenu contenu = pieces.lire(piece);
            if (contenu == null) {
                return ResponseEntity.badRequest()
                        .body(java.util.Map.of("erreur", "Choisissez d'abord un fichier."));
            }
            return ResponseEntity.ok(lecture.lire(contenu));
        } catch (CashDocumentService.InvalidDocumentException | DocumentScanService.ScanException e) {
            return ResponseEntity.badRequest().body(java.util.Map.of("erreur", e.getMessage()));
        }
    }

    @PostMapping("/piece/{documentId}/supprimer")
    public String supprimerPiece(@PathVariable Long documentId, RedirectAttributes redirect) {
        CashDocument document = pieces.require(documentId);
        Long mouvement = document.getEntry().getId();
        pieces.supprimer(documentId);
        redirect.addFlashAttribute("info", "Pièce justificative supprimée.");
        return "redirect:/compta/livre/" + mouvement + "/modifier";
    }

    @PostMapping("/livre/{id}/supprimer")
    public String supprimer(@PathVariable Long id, RedirectAttributes redirect) {
        CashEntry entry = comptabilite.require(id);
        Long clubId = entry.getClub().getId();
        int annee = entry.getEntryDate().getYear();
        comptabilite.supprimer(id);
        redirect.addFlashAttribute("info", "Mouvement supprimé du livre.");
        return "redirect:/compta/livre?club=" + clubId + "&annee=" + annee;
    }

    // ------------------------------------------------------------- outils

    /** Ce que le formulaire a besoin de proposer. */
    private void preparer(Model model, Club club, List<Club> clubs, CashEntry existant) {
        model.addAttribute("club", club);
        model.addAttribute("clubs", clubs);
        model.addAttribute("plusieursClubs", clubs.size() > 1);
        // Les libelles proposes, rubrique par rubrique — l'historique fige de
        // PlanComptable, complete des sous-categories qu'un administrateur
        // systeme a ajoutees depuis. Poses par le modele et non lus par
        // T(PlanComptable) depuis le gabarit : les classes statiques sont
        // interdites dans un argument de fragment, et cette distinction a
        // deja coute une erreur 500 sur la fiche club.
        model.addAttribute("planComptable", planComptable.tout());
        model.addAttribute("rubriquesRecette", CashCategory.of(CashDirection.RECETTE));
        model.addAttribute("rubriquesDepense", CashCategory.of(CashDirection.DEPENSE));
        model.addAttribute("moyens", PaymentMethod.values());
        model.addAttribute("existant", existant);
        model.addAttribute("moduleEnAttente", null);
        model.addAttribute("pieces", existant == null ? List.of() : pieces.of(existant.getId()));
        // Sans cle d'API, le bouton de lecture n'apparait pas : proposer une
        // fonction qui repondra « non configuree » ne serait pas la proposer.
        model.addAttribute("lectureDisponible", lecture.isEnabled());
        model.addAttribute("ligneBancaire", null);
    }

    /** Les clubs dont la personne peut voir la comptabilite. */
    private List<Club> clubsVisibles() {
        List<Club> visibles = new ArrayList<>();
        for (Club club : clubService.allClubs()) {
            if (guard.canAccessClub(club.getId())) {
                visibles.add(club);
            }
        }
        return visibles;
    }

    /**
     * Le club demande s'il est accessible ; le club actif sinon ; le premier a
     * defaut. Un identifiant inaccessible est refuse plutot que silencieusement
     * remplace : la personne doit savoir qu'elle regarde un autre livre.
     */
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

    /** L'exercice demande, borne au raisonnable : l'annee en cours a defaut. */
    /**
     * L'exercice a ouvrir : celui demande, ou — quand rien n'est demande et que
     * l'annee civile en cours est vide — le dernier qui porte des mouvements.
     *
     * <p>C'est la regle que l'ecran banque appliquait deja seul. Le tableau de
     * bord et le livre restaient, eux, sur l'annee en cours : au 1er janvier,
     * ou apres l'import d'un extrait de l'an dernier, ils affichaient zero
     * pendant que l'onglet banque montrait des centaines de lignes. Deux
     * ecrans du meme module ne peuvent pas repondre deux annees differentes.</p>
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

    /** Les derniers mouvements inscrits, les plus recents d'abord. */
    private List<CashEntry> derniers(List<CashEntry> mouvements, int combien) {
        List<CashEntry> copie = new ArrayList<>(mouvements);
        java.util.Collections.reverse(copie);
        return copie.size() <= combien ? copie : copie.subList(0, combien);
    }
}
