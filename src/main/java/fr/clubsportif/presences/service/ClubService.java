package fr.clubsportif.presences.service;

import fr.clubsportif.presences.domain.Club;
import fr.clubsportif.presences.domain.ClubMembership;
import fr.clubsportif.presences.domain.Monitor;
import fr.clubsportif.presences.domain.TrainingGroup;
import fr.clubsportif.presences.repository.*;
import fr.clubsportif.presences.security.AccessGuard;
import fr.clubsportif.presences.web.form.ClubForm;
import fr.clubsportif.presences.web.form.ComptesPageGardeForm;
import fr.clubsportif.presences.web.form.GroupForm;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

/** Gestion des clubs et des groupes depuis l'interface d'administration. */
@Service
public class ClubService {

    private final ClubRepository clubRepository;
    private final TrainingGroupRepository groupRepository;
    private final MonitorRepository monitorRepository;
    private final StudentRepository studentRepository;
    private final TrainingSessionRepository sessionRepository;
    private final fr.clubsportif.presences.repository.CashEntryRepository cashEntryRepository;
    private final fr.clubsportif.presences.repository.FeeRateRepository feeRateRepository;
    private final fr.clubsportif.presences.repository.SurveyRepository surveyRepository;
    private final fr.clubsportif.presences.repository.OpeningBalanceRepository openingBalanceRepository;
    private final fr.clubsportif.presences.repository.CoursAttaqueRepository coursAttaqueRepository;
    private final fr.clubsportif.presences.repository.CoursSeanceRepository coursSeanceRepository;
    private final fr.clubsportif.presences.repository.ClubEventRepository clubEventRepository;
    private final fr.clubsportif.presences.repository.BoardDocumentRepository boardDocumentRepository;
    private final AccessGuard guard;

    public ClubService(ClubRepository clubRepository,
                       TrainingGroupRepository groupRepository,
                       MonitorRepository monitorRepository,
                       StudentRepository studentRepository,
                       TrainingSessionRepository sessionRepository,
                       fr.clubsportif.presences.repository.CashEntryRepository cashEntryRepository,
                       fr.clubsportif.presences.repository.FeeRateRepository feeRateRepository,
                       fr.clubsportif.presences.repository.SurveyRepository surveyRepository,
                       fr.clubsportif.presences.repository.OpeningBalanceRepository openingBalanceRepository,
                       fr.clubsportif.presences.repository.CoursAttaqueRepository coursAttaqueRepository,
                       fr.clubsportif.presences.repository.CoursSeanceRepository coursSeanceRepository,
                       fr.clubsportif.presences.repository.ClubEventRepository clubEventRepository,
                       fr.clubsportif.presences.repository.BoardDocumentRepository boardDocumentRepository,
                       AccessGuard guard) {
        this.clubRepository = clubRepository;
        this.groupRepository = groupRepository;
        this.monitorRepository = monitorRepository;
        this.studentRepository = studentRepository;
        this.sessionRepository = sessionRepository;
        this.cashEntryRepository = cashEntryRepository;
        this.feeRateRepository = feeRateRepository;
        this.surveyRepository = surveyRepository;
        this.openingBalanceRepository = openingBalanceRepository;
        this.coursAttaqueRepository = coursAttaqueRepository;
        this.coursSeanceRepository = coursSeanceRepository;
        this.clubEventRepository = clubEventRepository;
        this.boardDocumentRepository = boardDocumentRepository;
        this.guard = guard;
    }

    // ------------------------------------------------------------------ club

    @Transactional(readOnly = true)
    public List<Club> allClubs() {
        return clubRepository.findAllByOrderByNameAsc();
    }

    @Transactional(readOnly = true)
    public Club requireClub(Long id) {
        return clubRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Club introuvable"));
    }

    /** Creation de club : reservee au sysadmin. */
    @Transactional
    public Club createClub(ClubForm form) {
        guard.requireSysadmin();
        Club club = new Club();
        applyClub(form, club);
        return clubRepository.save(club);
    }

    @Transactional
    public Club updateClub(Long id, ClubForm form) {
        Club club = requireClub(id);
        guard.requireClubAccess(id);
        applyClub(form, club);
        return clubRepository.save(club);
    }

    @Transactional
    public void deleteClub(Long id) {
        guard.requireSysadmin();
        Club club = requireClub(id);
        if (groupRepository.countByClub(club) > 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Ce club contient encore des groupes. Supprimez-les d'abord ou desactivez le club.");
        }
        // Le livre comptable retiendrait le club par sa cle etrangere, en SQL
        // brut et sur un ecran d'erreur. La question se pose donc ici, ou l'on
        // peut encore expliquer pourquoi.
        if (cashEntryRepository.countByClubId(club.getId()) > 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Ce club a une comptabilite. Un livre ne se supprime pas : desactivez le club.");
        }
        // Le bareme des cotisations tient au club de la meme facon. Il ne porte
        // aucun euro, mais la cle etrangere ne fait pas la difference : mieux
        // vaut le dire ici qu'a l'ecran d'erreur.
        if (feeRateRepository.countByClubId(club.getId()) > 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Ce club a un bareme de cotisations. Supprimez-le d'abord ou desactivez le club.");
        }
        // Le solde d'ouverture aussi. Il ne porte aucun mouvement, mais il ne
        // se recalcule pas : le perdre obligerait a retrouver un extrait
        // bancaire vieux d'un an.
        if (openingBalanceRepository.countByClubId(club.getId()) > 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Ce club a un solde d'ouverture. Supprimez-le d'abord ou desactivez le club.");
        }
        // Les sondages appartiennent au club, comme le reste. Un sondage porte
        // des reponses de gens qui ont pris le temps de repondre : on ne les
        // efface pas en passant, par un bouton dont le libelle parle de club.
        if (surveyRepository.countByClubId(club.getId()) > 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Ce club a des sondages. Supprimez-les d'abord ou desactivez le club.");
        }
        // Le programme technique du module Cours. Aucune de ses tables n'a de
        // cascade vers le club : sans ce controle, la suppression partait en
        // violation de cle etrangere, avec un message de PostgreSQL brut.
        if (coursAttaqueRepository.countByClub(club) > 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Ce club a un programme technique (module Cours). "
                            + "Supprimez-le d'abord ou desactivez le club.");
        }
        // Les stages et le depot du CA tiennent au club par leur cle etrangere,
        // sans cascade : sans ces deux controles, la suppression repartait en
        // violation de cle etrangere, avec un message de PostgreSQL brut.
        if (clubEventRepository.countByClub_Id(club.getId()) > 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Ce club a des stages. Supprimez-les d'abord ou desactivez le club.");
        }
        if (boardDocumentRepository.countByClub_Id(club.getId()) > 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Ce club a un depot du conseil d'administration. "
                            + "Videz-le d'abord ou desactivez le club.");
        }
        clubRepository.delete(club);
    }

    /**
     * Enregistre la personnalisation de la page de garde des comptes —
     * intitule, adresse, titre et mention libre. Le numero d'entreprise n'y
     * figure pas : il reste une donnee d'identification de la fiche du club,
     * jamais un reglage de mise en forme de ce document.
     */
    @Transactional
    public Club updateComptesPageGarde(ComptesPageGardeForm form) {
        Club club = requireClub(form.getClubId());
        guard.requireClubAccess(club.getId());
        club.setComptesIntitule(blankToNull(form.getIntitule()));
        club.setComptesAdresse(blankToNull(form.getAdresse()));
        club.setComptesTitre(blankToNull(form.getTitre()));
        club.setComptesMentionLibre(blankToNull(form.getMentionLibre()));
        return clubRepository.save(club);
    }

    /**
     * Le compte du club, saisi depuis l'onglet Parametre de la comptabilite.
     *
     * <h2>Pourquoi celui-ci se modifie la, et pas le numero d'entreprise</h2>
     * L'IBAN sert a la comptabilite elle-meme : c'est lui qui dit, sur un
     * extrait, quelle ligne est le club et quelle ligne est la contrepartie.
     * Le numero d'entreprise, lui, n'est qu'imprime — il reste donc sur la
     * fiche du club, ou vivent les donnees d'identification.
     *
     * <p>La forme de l'IBAN est verifiee par {@link #ibanPropre(String)},
     * exactement comme depuis la fiche du club : un compte accepte ici et
     * refuse la-bas serait une difference que rien n'expliquerait.</p>
     */
    /**
     * Ce que la convention de volontariat dit de l'organisation.
     *
     * <p>Le numero d'entreprise et l'IBAN n'y figurent pas : ils vivent deja
     * ailleurs sur la fiche, et les ressaisir ici les ferait diverger le jour
     * ou l'un des deux serait corrige. Tout est facultatif — une donnee absente
     * retire sa ligne de la convention plutot que d'y laisser un champ vide.</p>
     */
    @Transactional
    public Club updateConvention(Long clubId, String siege, String telephone, String statut,
                                 String but, String activite, String lieu,
                                 String assureur, String police) {
        Club club = requireClub(clubId);
        guard.requireClubAccess(club.getId());
        club.setConventionSiege(blankToNull(siege));
        club.setConventionTelephone(blankToNull(telephone));
        club.setConventionStatut(blankToNull(statut));
        club.setConventionBut(blankToNull(but));
        club.setConventionActivite(blankToNull(activite));
        club.setConventionLieu(blankToNull(lieu));
        club.setConventionAssureur(blankToNull(assureur));
        club.setConventionPolice(blankToNull(police));
        return clubRepository.save(club);
    }

    @Transactional
    public Club updateComptaBanque(Long clubId, String iban, String bankName) {
        Club club = requireClub(clubId);
        guard.requireClubAccess(club.getId());
        club.setIban(ibanPropre(iban));
        club.setBankName(blankToNull(bankName));
        return clubRepository.save(club);
    }

    // ---------------------------------------------------------------- groupe

    @Transactional(readOnly = true)
    public List<TrainingGroup> groupsOf(Club club) {
        return groupRepository.findByClubOrderByNameAsc(club);
    }

    @Transactional(readOnly = true)
    public TrainingGroup requireGroup(Long id) {
        return groupRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Groupe introuvable"));
    }

    @Transactional
    public TrainingGroup createGroup(GroupForm form) {
        guard.requireClubAccess(form.getClubId());
        Club club = requireClub(form.getClubId());
        TrainingGroup group = new TrainingGroup();
        group.setClub(club);
        applyGroup(form, group);
        return groupRepository.save(group);
    }

    @Transactional
    public TrainingGroup updateGroup(Long id, GroupForm form) {
        TrainingGroup group = requireGroup(id);
        guard.requireClubAccess(group.getClub().getId());
        applyGroup(form, group);
        return groupRepository.save(group);
    }

    @Transactional
    public void deleteGroup(Long id) {
        TrainingGroup group = requireGroup(id);
        guard.requireClubAccess(group.getClub().getId());

        if (!sessionRepository.findByGroupOrderByDateDesc(group).isEmpty()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Ce groupe a un historique de seances. Desactivez-le plutot que de le supprimer.");
        }
        // TOUS les eleves, pas seulement les actifs. Un eleve desactive garde sa
        // ligne et sa cle etrangere vers le groupe : ne compter que les actifs
        // rendait la suppression possible juste apres avoir desactive tout le
        // monde — ce que l'application recommande — et la base la refusait par
        // une page 500.
        if (studentRepository.countByGroup(group) > 0 || monitorRepository.countByGroup(group) > 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Ce groupe contient encore des eleves ou des moniteurs, actifs ou non. "
                            + "Desactivez le groupe plutot que de le supprimer.");
        }
        // Les cours generes tiennent au groupe par une cle etrangere sans
        // cascade. Un groupe peut n'avoir aucune seance d'appel et pourtant des
        // cours jusqu'en juin : le controle precedent ne le voyait pas.
        if (coursSeanceRepository.countByGroup(group) > 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Ce groupe a des cours generes (module Cours). "
                            + "Desactivez-le plutot que de le supprimer.");
        }
        groupRepository.delete(group);
    }

    /** Un IBAN sans separateurs, en majuscules ; null s'il n'en a pas la forme. */
    /**
     * La forme de l'IBAN est verifiee par {@link fr.clubsportif.presences.domain.Iban},
     * partage avec les deux autres ecrans qui en saisissent un. Le refus est
     * traduit ici en 400 : c'est la couche web qui sait quoi faire d'un refus,
     * le domaine se contente de dire non.
     */
    private String ibanPropre(String valeur) {
        try {
            return fr.clubsportif.presences.domain.Iban.propre(valeur);
        } catch (IllegalArgumentException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, e.getMessage());
        }
    }

    /** Les lignes non vides, telles quelles, ou null si le champ ne dit rien. */
    private String mutuellesPropres(String saisi) {
        java.util.List<String> lignes = fr.clubsportif.presences.domain.Mutuelles.lignes(saisi);
        return lignes.isEmpty() ? null : String.join("\n", lignes);
    }

    private void applyClub(ClubForm form, Club club) {
        club.setName(form.getName().trim());
        club.setCity(blankToNull(form.getCity()));
        club.setContactEmail(blankToNull(form.getContactEmail()));
        club.setNumeroEntreprise(blankToNull(form.getNumeroEntreprise()));
        // L'IBAN est range sans espaces ni points : c'est sous cette forme
        // qu'il sera compare a celui d'un extrait, et normaliser a la lecture
        // reviendrait a le refaire a chaque comparaison.
        club.setIban(ibanPropre(form.getIban()));
        club.setBankName(blankToNull(form.getBankName()));
        // Une mutualite par ligne, sans les blancs de bord : le champ est
        // saisi a la main, et une ligne vide au milieu ne doit pas devenir un
        // nom a chercher dans tous les libelles.
        club.setMutuelles(mutuellesPropres(form.getMutuelles()));
        club.setAbsenceThresholdWeeks(form.getAbsenceThresholdWeeks());
        club.setActive(form.isActive());

        // Les jours du club, et sa repartition des eleves. Un club sans jour
        // n'aurait aucune seance possible : le dimanche reste le repli.
        // Aucun jour coche : on REFUSE, au lieu d'inventer le dimanche.
        //
        // Le repli silencieux a coute une soiree. Un second club ne donnant
        // cours que le jeudi a ete cree sans que la case soit cochee ; il est
        // devenu un club du dimanche sans rien dire. Ensuite, la fiche d'un
        // groupe ne proposait que le dimanche — les jours d'un groupe sont pris
        // parmi ceux du club — et l'on cherchait pourquoi le jeudi
        // n'apparaissait pas, a trois ecrans de la cause.
        //
        // Un club sans jour de cours n'existe pas : c'est une saisie a finir,
        // et le dire coute une phrase.
        var jours = form.daysAsSet();
        if (jours.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Cochez au moins un jour de cours : les groupes et les eleves de ce club "
                            + "ne pourront choisir que parmi eux.");
        }
        club.setDays(jours);

        // Les groupes ne peuvent contenir que des jours ouverts par le club, et
        // ne peuvent pas se chevaucher : un jour dans les deux ne trancherait
        // rien, et la regle « un eleve dans un seul groupe » perdrait son sens.
        var a = intersection(form.trackAAsSet(), club.getDays());
        var b = intersection(form.trackBAsSet(), club.getDays());
        for (java.time.DayOfWeek jour : a) {
            if (b.contains(jour)) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        "Le jour « " + fr.clubsportif.presences.domain.TrainingDays.label(jour)
                                + " » ne peut pas appartenir aux deux groupes.");
            }
        }
        club.setTrackAName(blankToNull(form.getTrackAName()));
        club.setTrackADays(fr.clubsportif.presences.domain.TrainingDays.format(a));
        club.setTrackBName(blankToNull(form.getTrackBName()));
        club.setTrackBDays(fr.clubsportif.presences.domain.TrainingDays.format(b));

        // Les jours ou encadrer suppose la ceinture noire, bornes eux aussi aux
        // jours du club : reserver un jour ou le club ne donne pas cours ne
        // refuserait jamais rien, et laisserait croire le contraire.
        club.setBlackBeltDaysSet(intersection(form.blackBeltAsSet(), club.getDays()));
    }

    private java.util.Set<java.time.DayOfWeek> intersection(
            java.util.Set<java.time.DayOfWeek> choisis, java.util.Set<java.time.DayOfWeek> ouverts) {
        java.util.Set<java.time.DayOfWeek> retenus = new java.util.LinkedHashSet<>(choisis);
        retenus.retainAll(ouverts);
        return retenus;
    }

    private void applyGroup(GroupForm form, TrainingGroup group) {
        group.setName(form.getName().trim());
        group.setLocation(blankToNull(form.getLocation()));
        group.setStartTime(form.getStartTime());
        group.setEndTime(form.getEndTime());
        group.setActive(form.isActive());

        if (form.getResponsibleMonitorId() == null) {
            group.setResponsibleMonitor(null);
        } else {
            Monitor responsible = monitorRepository.findById(form.getResponsibleMonitorId())
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Moniteur introuvable"));

            // Le rattachement se lit dans l'appartenance AU CLUB DE CE GROUPE,
            // et non dans le club affiche.
            //
            // Monitor.getGroup() rend le groupe de l'appartenance ACTIVE — le
            // club que cette personne-la a selectionne pour elle-meme. Une
            // monitrice qui encadre a Ciney et a Namur, et qui avait Namur
            // affiche, ne pouvait donc pas etre designee responsable de son
            // groupe de Ciney : la verification comparait son groupe namurois
            // au groupe cinacien, et refusait. C'est la meme confusion que
            // celle corrigee dans AccessGuard, restee ici.
            ClubMembership membership = group.getClub() == null
                    ? null : responsible.membershipIn(group.getClub());

            // « Encadre-t-il ce groupe », et non « est-ce SON groupe » : depuis
            // qu'un moniteur peut en encadrer plusieurs, la seconde question
            // refuserait de nommer responsable du mardi celui dont le
            // rattachement est le dimanche — alors qu'il y est bien.
            if (membership == null || group.getId() == null
                    || !membership.encadre(group.getId())) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        group.getId() == null
                            ? "Enregistrez d'abord le groupe, puis rattachez-y ce moniteur avant "
                              + "d'en faire le responsable."
                            : "Le responsable doit d'abord etre rattache a ce groupe.");
            }
            group.setResponsibleMonitor(responsible);
        }

        appliquerLesJours(form, group);
        appliquerLesHoraires(form, group);
    }

    /**
     * Les horaires propres a chaque jour.
     *
     * <h2>Apres les jours, et pas avant</h2>
     * {@code nettoyerHoraires()} retire les lignes des jours que le groupe n'a
     * plus. Appelee avant {@code appliquerLesJours}, elle aurait travaille sur
     * l'ancienne liste : decocher le mardi aurait laisse derriere lui un horaire
     * de mardi, invisible a l'ecran et pret a resurgir le jour ou l'on recoche
     * ce jour-la avec un autre creneau en tete.
     */
    private void appliquerLesHoraires(GroupForm form, TrainingGroup group) {
        for (java.time.DayOfWeek jour : group.getDays()) {
            group.definirHoraire(jour, form.debutDe(jour), form.finDe(jour));
        }
        group.nettoyerHoraires();
    }

    /** Un groupe s'entraine au plus deux jours par semaine. */
    public static final int JOURS_MAX_PAR_GROUPE = 2;

    /**
     * Les jours d'entrainement d'un groupe.
     *
     * <h2>N'importe quel jour, et le club suit</h2>
     * Les jours etaient bornes a ceux du club : on ne pouvait pas ouvrir un
     * groupe du jeudi tant que le jeudi n'etait pas declare sur la fiche du
     * club, deux ecrans plus loin. La borne a saute — le formulaire propose les
     * sept jours — et c'est desormais <strong>le club qui adopte</strong> le
     * jour choisi par l'un de ses groupes.
     *
     * <p>Ce n'est pas une commodite : {@code Club.acceptsForStudent} exige que
     * les jours d'un eleve figurent parmi ceux du club. Sans cette adoption, on
     * pourrait creer le groupe du jeudi puis se voir refuser chacun de ses
     * eleves, par une regle enoncee ailleurs. Le club reste la liste de
     * reference ; il cesse seulement d'etre une porte fermee.</p>
     *
     * <h2>Deux jours au plus</h2>
     * Un groupe est un creneau, pas un agenda. Au-dela de deux jours, ce sont
     * deux groupes — et c'est ce que la feuille d'appel, les statistiques et la
     * repartition des eleves supposent tous. La borne est verifiee ici, cote
     * serveur : l'ecran la rappelle, il ne la garantit pas.
     */
    private void appliquerLesJours(GroupForm form, TrainingGroup group) {
        var jours = form.daysAsSet();
        if (jours.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Choisissez au moins un jour d'entrainement pour ce groupe.");
        }
        if (jours.size() > JOURS_MAX_PAR_GROUPE) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Un groupe s'entraine au plus " + JOURS_MAX_PAR_GROUPE
                            + " jours par semaine. Au-dela, ouvrez un second groupe : "
                            + "c'est ce que supposent la feuille d'appel et la repartition des eleves.");
        }
        group.setDays(jours);

        // Le club adopte les jours de ses groupes.
        Club club = group.getClub();
        if (club == null) {
            return;
        }
        var duClub = new java.util.LinkedHashSet<>(club.getDays());
        if (duClub.addAll(jours)) {
            club.setDays(fr.clubsportif.presences.domain.TrainingDays.ordonner(duClub));
            clubRepository.save(club);
        }
    }

    /**
     * Les jours d'un groupe que la repartition des eleves du club ne couvre pas.
     *
     * <p>Un club qui repartit ses eleves en deux groupes de jours refuse tout
     * eleve dont les jours ne tiennent pas entierement dans l'un des deux. Le
     * groupe peut donc exister, et ses inscriptions echouer une a une, sur un
     * message qui parle d'un ecran qu'on n'a pas ouvert. Mieux vaut le dire au
     * moment ou l'on cree le groupe.</p>
     */
    public String joursHorsRepartition(TrainingGroup group) {
        Club club = group == null ? null : group.getClub();
        if (club == null || !club.hasTracks()) {
            return null;
        }
        var manquants = new java.util.LinkedHashSet<java.time.DayOfWeek>();
        for (java.time.DayOfWeek jour : group.getDays()) {
            if (!club.getTrackADaysSet().contains(jour) && !club.getTrackBDaysSet().contains(jour)) {
                manquants.add(jour);
            }
        }
        if (manquants.isEmpty()) {
            return null;
        }
        return "Le " + fr.clubsportif.presences.domain.TrainingDays.label(manquants)
                + " ne figure dans aucun groupe de jours du club (" + club.tracksLabel()
                + "). Tant qu'il n'y sera pas, aucun eleve ne pourra etre inscrit ce jour-la : "
                + "completez la repartition sur la fiche du club.";
    }

    private String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
