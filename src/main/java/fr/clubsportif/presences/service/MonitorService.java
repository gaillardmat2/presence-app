package fr.clubsportif.presences.service;

import fr.clubsportif.presences.domain.*;
import fr.clubsportif.presences.repository.*;
import fr.clubsportif.presences.security.AccessGuard;
import fr.clubsportif.presences.web.form.MonitorForm;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.ArrayList;
import java.util.List;

/**
 * Gestion des moniteurs depuis l'administration.
 *
 * <p>Un moniteur appartient a un ou plusieurs clubs, avec un role propre a
 * chacun, et y encadre <strong>autant de groupes qu'il le faut</strong> — un
 * rattachement, celui qui s'ouvre a la connexion, et les autres en plus. Les
 * administrateurs sont choisis parmi les moniteurs existants.</p>
 *
 * <p>Deux ecrans touchent aux groupes, et ils ne font pas la meme chose : la
 * fiche du <em>groupe</em> ajoute et retire, la fiche du <em>moniteur</em>
 * designe seulement lequel de ses groupes est le rattachement. Aucune des deux
 * ne retire quelqu'un sans qu'on l'ait demande.</p>
 */
@Service
public class MonitorService {

    /**
     * Plafond d'administrateurs systeme. Ce role donne acces a tous les clubs et
     * aux parametres du systeme : le limiter est une decision de securite, pas
     * une contrainte technique.
     */
    public static final int SYSADMIN_LIMIT = 6;

    private final MonitorRepository monitorRepository;
    private final ClubRepository clubRepository;
    private final TrainingGroupRepository groupRepository;
    private final InvitationTokenRepository invitationRepository;
    private final PasswordResetTokenRepository resetRepository;
    private final MonitorAttendanceRepository monitorAttendanceRepository;
    private final AccountService accountService;
    private final AccessGuard guard;
    private final AccountJournal journal;
    private final ClubMembershipRepository membershipRepository;
    private final PersonService personService;
    private final org.springframework.jdbc.core.JdbcTemplate jdbc;

    public MonitorService(MonitorRepository monitorRepository,
                          ClubRepository clubRepository,
                          TrainingGroupRepository groupRepository,
                          InvitationTokenRepository invitationRepository,
                          PasswordResetTokenRepository resetRepository,
                          MonitorAttendanceRepository monitorAttendanceRepository,
                          AccountService accountService,
                          AccessGuard guard,
                          AccountJournal journal,
                          ClubMembershipRepository membershipRepository,
                          PersonService personService,
                          org.springframework.jdbc.core.JdbcTemplate jdbc) {
        this.monitorRepository = monitorRepository;
        this.clubRepository = clubRepository;
        this.groupRepository = groupRepository;
        this.invitationRepository = invitationRepository;
        this.resetRepository = resetRepository;
        this.monitorAttendanceRepository = monitorAttendanceRepository;
        this.accountService = accountService;
        this.guard = guard;
        this.journal = journal;
        this.membershipRepository = membershipRepository;
        this.personService = personService;
        this.jdbc = jdbc;
    }

    @Transactional(readOnly = true)
    public Monitor require(Long id) {
        return monitorRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Moniteur introuvable"));
    }

    @Transactional(readOnly = true)
    public List<Monitor> ofClub(Club club) {
        return monitorRepository.findByClubOrderByLastNameAscFirstNameAsc(club);
    }

    /** Appartenances a un club, pour l'ecran d'administration des moniteurs. */
    @Transactional(readOnly = true)
    public List<ClubMembership> membershipsOfClub(Club club) {
        return membershipRepository.findByClubOrderByMonitor_LastNameAscMonitor_FirstNameAsc(club);
    }

    /** Tous ceux qui encadrent ce groupe : par rattachement, ou en plus. */
    @Transactional(readOnly = true)
    public List<Monitor> ofGroup(TrainingGroup group) {
        return monitorRepository.findEncadrantsDuGroupe(group);
    }

    /**
     * Les moniteurs du club qu'on peut encore ajouter a ce groupe.
     *
     * <h2>Ce que la liste proposait, et pourquoi c'etait un mur</h2>
     * Elle ne montrait que les moniteurs <em>sans aucun groupe</em>. Celui qui
     * tenait deja le dimanche n'y figurait donc pas, et il n'existait aucun
     * ecran pour l'ajouter au cours du mardi : la seule facon d'y arriver etait
     * de changer son groupe sur sa fiche, ce qui le retirait du dimanche sans
     * le dire. La liste nomme desormais la seule condition qui compte —
     * <strong>ne pas deja encadrer ce groupe-ci</strong>.
     *
     * <p>Le filtre est fait en memoire, sur la liste des moniteurs du club :
     * quelques dizaines de lignes, deja chargees pour l'ecran. Une requete
     * l'exprimant en JPQL demanderait une sous-requete correlee pour gagner un
     * aller-retour sur un ensemble de cette taille.</p>
     */
    @Transactional(readOnly = true)
    public List<Monitor> attachablesTo(TrainingGroup group) {
        Club club = group.getClub();
        List<Monitor> resultat = new ArrayList<>();
        for (Monitor monitor : monitorRepository.findByClubOrderByLastNameAscFirstNameAsc(club)) {
            ClubMembership membership = monitor.membershipIn(club.getId());
            if (membership != null && membership.encadre(group.getId())) {
                continue;
            }
            resultat.add(monitor);
        }
        return resultat;
    }

    /**
     * Moniteurs qui encadrent ailleurs. Seuls leur nom et leur prenom sont
     * exposes : de quoi reconnaitre la personne que l'on accueille, sans ouvrir
     * l'annuaire d'un autre club.
     */
    @Transactional(readOnly = true)
    public List<Monitor> outsideOf(Club club) {
        return monitorRepository.findOutsideClub(club);
    }

    /**
     * Ajoute un groupe a ceux qu'un moniteur encadre. S'il n'appartenait pas
     * encore au club, il y est accueilli au passage, comme simple moniteur :
     * c'est le cas de la personne qui encadre deja dans un autre club.
     *
     * <h2>Ajouter, et non remplacer</h2>
     * Ce geste remplacait le groupe : ajouter quelqu'un au cours du mardi le
     * retirait du dimanche, en silence. Le premier groupe devient donc le
     * rattachement, et les suivants s'ajoutent. Un moniteur qui encadre deux
     * cours est la situation ordinaire d'un petit club, pas une exception a
     * corriger.
     */
    @Transactional
    public void assignToGroup(Long groupId, Long monitorId) {
        TrainingGroup group = groupRepository.findById(groupId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Groupe introuvable"));
        Club club = group.getClub();
        guard.requireClubAccess(club.getId());

        Monitor monitor = require(monitorId);
        boolean nouveau = !monitor.belongsTo(club.getId());
        ClubMembership membership = monitor.join(club);
        if (nouveau) {
            membership.setRole(Role.MONITOR);
        }

        if (membership.encadre(groupId)) {
            return;
        }
        boolean premier = membership.getGroup() == null;
        if (premier) {
            membership.setGroup(group);
        } else {
            membership.getExtraGroups().add(group);
        }
        monitorRepository.save(monitor);

        journal.recordAdmin(monitor, nouveau
                ? "Vous etes maintenant rattache au club " + club.getName()
                        + ", groupe " + group.getName() + "."
                : "Vous encadrez maintenant le groupe " + group.getName() + ".");
    }

    /**
     * Retire un groupe de ceux qu'un moniteur encadre, sans le retirer du club.
     *
     * <p>Le groupe retire peut etre le rattachement ou un groupe
     * supplementaire ; l'ecran ne fait pas la difference, et cette methode non
     * plus. Retirer le rattachement alors qu'il reste des groupes
     * supplementaires en promeut un : un moniteur qui encadre encore quelque
     * chose ne doit pas se retrouver « sans groupe », etat qui lui ouvrirait
     * l'ecran de demande de rattachement.</p>
     */
    @Transactional
    public void removeFromGroup(Long groupId, Long monitorId) {
        TrainingGroup group = groupRepository.findById(groupId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Groupe introuvable"));
        guard.requireClubAccess(group.getClub().getId());

        Monitor monitor = require(monitorId);
        ClubMembership membership = monitor.membershipIn(group.getClub().getId());
        if (membership == null || !membership.encadre(groupId)) {
            return;
        }

        // Un moniteur qui quitte un groupe n'en reste pas le responsable.
        if (group.getResponsibleMonitor() != null
                && group.getResponsibleMonitor().getId().equals(monitor.getId())) {
            group.setResponsibleMonitor(null);
            groupRepository.save(group);
        }

        membership.getExtraGroups().removeIf(g -> groupId.equals(g.getId()));

        String message = "Vous n'encadrez plus le groupe " + group.getName() + ".";
        if (membership.getGroup() != null && groupId.equals(membership.getGroup().getId())) {
            // Le rattachement disparait : un des groupes encadres en plus prend
            // sa place. Lequel ne peut pas se decider au hasard.
            //
            // Les extras vivent dans un Set Hibernate et TrainingGroup ne
            // definit pas equals : l'ordre d'iteration change d'une requete a
            // l'autre. Prendre « le premier » revenait donc a promouvoir un
            // groupe different a chaque fois, et le rattachement est ce qui
            // s'ouvre a la connexion — la personne trouvait un autre groupe
            // devant elle sans avoir rien fait. On trie, et on le dit.
            TrainingGroup promu = premierParNom(membership.getExtraGroups());
            if (promu != null) {
                membership.getExtraGroups().remove(promu);
                membership.setGroup(promu);
                message += " Votre groupe d'accueil est maintenant " + promu.getName() + ".";
            } else {
                membership.setGroup(null);
            }
        }
        monitorRepository.save(monitor);
        journal.recordAdmin(monitor, message);
    }

    /**
     * Moniteurs du club auxquels on peut encore accorder l'acces a
     * l'administration : ceux qui ont uniquement le role MONITOR.
     * C'est la liste du menu deroulant demande au point 6.
     */
    @Transactional(readOnly = true)
    public List<Monitor> assignableAdmins(Club club) {
        return monitorRepository.findByClubAndRoleOrderByLastNameAscFirstNameAsc(club, Role.MONITOR);
    }

    @Transactional(readOnly = true)
    public List<Monitor> currentAdmins(Club club) {
        return monitorRepository.findByClubAndRoleInOrderByLastNameAsc(club, List.of(Role.CLUB_ADMIN, Role.SYSADMIN));
    }

    @Transactional
    public Monitor create(MonitorForm form, Monitor author) {
        guard.requireClubAccess(form.getClubId());
        String email = normalizeEmail(form.getEmail());
        if (monitorRepository.existsByEmailIgnoreCase(email)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Un compte utilise deja cette adresse e-mail");
        }
        Club club = requireClub(form.getClubId());

        Monitor monitor = new Monitor();
        applyIdentity(form, monitor, email);

        // Le grade AVANT les jours encadres, et l'ordre n'est pas cosmetique :
        // applyMembership refuse un jour reserve aux ceintures noires a qui n'en
        // a pas. Ecrit apres, il aurait fallu creer le compte sans le jour,
        // poser la ceinture, puis rouvrir la fiche pour cocher le jour.
        fr.clubsportif.presences.domain.Belt arrivee =
                fr.clubsportif.presences.domain.Belt.parse(form.getBelt());
        if (arrivee != null) {
            monitorRepository.save(monitor);
            personService.ensureFor(monitor);
            personService.setBelt(monitor.getPerson(), arrivee.getCategory(), arrivee, author, null);
        }

        applyMembership(form, monitor, club);
        monitorRepository.save(monitor);

        if (form.isSendInvitation()) {
            accountService.invite(monitor, author);
        }
        return monitor;
    }

    /**
     * Mise a jour depuis l'administration d'un club. Le formulaire porte sur
     * <strong>ce club-la</strong> : role, groupe et acces aux statistiques
     * concernent cette appartenance, pas les autres clubs du moniteur. Si le
     * moniteur n'y appartenait pas encore, l'appartenance est creee.
     */
    @Transactional
    public Monitor update(Long id, MonitorForm form) {
        // Le compte d'abord, le club du formulaire ensuite : verifier le second
        // seul revenait a laisser choisir a l'appelant la porte par laquelle il
        // entre. Voir requireManageable.
        Monitor monitor = requireManageable(id);
        Club club = requireClub(form.getClubId());
        guard.requireClubAccess(club.getId());

        String email = normalizeEmail(form.getEmail());
        if (!email.equalsIgnoreCase(monitor.getEmail()) && monitorRepository.existsByEmailIgnoreCase(email)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Un compte utilise deja cette adresse e-mail");
        }

        String identiteAvant = identite(monitor);
        applyIdentity(form, monitor, email);
        applyMembership(form, monitor, club);
        Monitor enregistre = monitorRepository.save(monitor);

        // Role, club, groupe et responsabilite sont annonces par
        // AccountChangeFilter des la requete suivante du moniteur concerne.
        // Restent les coordonnees, qu'il n'a pas modifiees lui-meme : sans cette
        // ligne, il verrait son adresse changer sans savoir pourquoi.
        if (!identite(enregistre).equals(identiteAvant)) {
            journal.recordAdmin(enregistre, "Vos coordonnees ont ete modifiees depuis l'administration.");
        }
        return enregistre;
    }

    /**
     * Rattache un moniteur existant a un club supplementaire. Reserve a qui
     * administre ce club : c'est lui qui accueille la personne.
     */
    @Transactional
    public void addMembership(Long monitorId, Long clubId, Role role, Long groupId) {
        Monitor monitor = require(monitorId);
        Club club = requireClub(clubId);
        guard.requireClubAccess(clubId);
        if (monitor.belongsTo(clubId)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Ce moniteur appartient deja a ce club");
        }
        ClubMembership membership = monitor.join(club);
        membership.setRole(clubRole(role));
        assignGroup(membership, groupId, club);
        monitorRepository.save(monitor);
        journal.recordAdmin(monitor, "Vous etes maintenant rattache au club " + club.getName() + ".");
    }

    /**
     * Retire un moniteur d'un club. Son compte subsiste : il peut encadrer
     * ailleurs. Le retrait libere aussi la responsabilite du groupe qu'il y
     * tenait — un groupe ne reste pas avec un responsable parti.
     */
    @Transactional
    public void removeMembership(Long monitorId, Long clubId) {
        Monitor monitor = require(monitorId);
        Club club = requireClub(clubId);
        guard.requireClubAccess(clubId);

        ClubMembership membership = monitor.membershipIn(clubId);
        if (membership == null) {
            return;
        }
        releaseResponsibility(monitor, club);
        monitor.getMemberships().remove(membership);
        if (clubId.equals(monitor.getActiveClubId())) {
            monitor.setActiveClubId(monitor.getMemberships().isEmpty()
                    ? null
                    : monitor.getMemberships().get(0).getClubId());
        }
        monitorRepository.save(monitor);
        journal.recordAdmin(monitor, "Vous n'etes plus rattache au club " + club.getName() + ".");
    }

    /**
     * Accorde ou retire le role d'administrateur systeme. Il ne depend d'aucun
     * club, et leur nombre est plafonne a {@value #SYSADMIN_LIMIT} : au-dela, le
     * role perdrait le peu d'exception qui en fait la valeur.
     */
    @Transactional
    public void setSysadmin(Long monitorId, boolean sysadmin) {
        guard.requireSysadmin();
        Monitor monitor = require(monitorId);
        if (monitor.isSysadmin() == sysadmin) {
            return;
        }
        if (sysadmin && monitorRepository.countBySysadminTrue() >= SYSADMIN_LIMIT) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Le nombre d'administrateurs systeme est limite a " + SYSADMIN_LIMIT
                            + ". Retirez le role a quelqu'un avant de l'accorder.");
        }
        monitor.setSysadmin(sysadmin);
        monitorRepository.save(monitor);
        journal.recordAdmin(monitor, sysadmin
                ? "Vous etes desormais administrateur systeme."
                : "Vous n'etes plus administrateur systeme.");
    }

    /**
     * Accorde ou retire le siege au conseil d'administration.
     *
     * <p>Accorde par un gerant du club ou un administrateur systeme : le CA est
     * l'affaire de l'ASBL, et son secretaire ne devrait pas avoir a demander a
     * l'informaticien d'ouvrir le depot a un nouvel elu. Le role n'ouvre que le
     * depot, et le depot ne montre que les clubs de la personne.</p>
     */
    @Transactional
    public void setBoardMember(Long monitorId, boolean membre) {
        Monitor monitor = requireManageable(monitorId);
        if (monitor.isBoardMember() == membre) {
            return;
        }
        monitor.setBoardMember(membre);
        monitorRepository.save(monitor);
        journal.recordAdmin(monitor, membre
                ? "Vous siegez desormais au conseil d'administration : le depot du CA vous est ouvert."
                : "Vous ne siegez plus au conseil d'administration.");
    }

    /** Les membres du conseil, pour l'ecran des administrateurs. */
    @Transactional(readOnly = true)
    public List<Monitor> membresDuCa() {
        List<Monitor> membres = new ArrayList<>();
        for (Monitor monitor : monitorRepository.findAllByOrderByLastNameAscFirstNameAsc()) {
            if (monitor.isBoardMember() && !monitor.isArchive()) {
                membres.add(monitor);
            }
        }
        return membres;
    }

    /** Ceux qu'on peut encore y nommer : les comptes actifs qui n'y sont pas. */
    @Transactional(readOnly = true)
    public List<Monitor> nommablesCa() {
        List<Monitor> nommables = new ArrayList<>();
        for (Monitor monitor : monitorRepository.findAllByOrderByLastNameAscFirstNameAsc()) {
            if (!monitor.isBoardMember() && monitor.isEnabled() && !monitor.isArchive()) {
                nommables.add(monitor);
            }
        }
        return nommables;
    }

    /** Places d'administrateur systeme encore disponibles. */
    @Transactional(readOnly = true)
    public long sysadminSlotsLeft() {
        return Math.max(0, SYSADMIN_LIMIT - monitorRepository.countBySysadminTrue());
    }

    @Transactional(readOnly = true)
    public List<Monitor> sysadmins() {
        return monitorRepository.findBySysadminTrueAndEnabledTrueOrderByLastNameAsc();
    }

    /**
     * Les moniteurs qu'on peut encore nommer administrateur systeme :
     * <strong>tous</strong>, tous clubs confondus, sauf ceux qui le sont deja.
     *
     * <h2>Pourquoi tous, et pas seulement les gerants de club</h2>
     * L'ecran ne proposait que les administrateurs du club affiche. Ce n'etait
     * pas une regle, c'etait une liste : le service, lui, n'a jamais rien exige
     * de tel. La consequence etait qu'il fallait d'abord nommer quelqu'un
     * gerant d'un club dont il n'avait que faire, pour pouvoir ensuite lui
     * donner l'acces systeme — et qu'il gardait au passage des droits sur ce
     * club, que personne ne songeait a lui retirer.
     *
     * <p>Les deux roles sont independants et le restent : le role systeme ne
     * porte sur aucun club, et l'appartenance a un club ne dit rien du systeme.
     * Celui qui tient les sauvegardes n'a pas a gerer un club pour cela.</p>
     *
     * <p>La liste ne filtre pas par club : le role n'en depend pas, et seul un
     * administrateur systeme peut l'accorder — {@link #setSysadmin} le
     * verifie.</p>
     */
    @Transactional(readOnly = true)
    public List<Monitor> nommablesSysadmin() {
        guard.requireSysadmin();
        List<Monitor> nommables = new ArrayList<>();
        for (Monitor monitor : monitorRepository.findAllByOrderByLastNameAscFirstNameAsc()) {
            if (!monitor.isSysadmin() && monitor.isEnabled() && !monitor.isArchive()) {
                nommables.add(monitor);
            }
        }
        return nommables;
    }

    /** Empreinte des champs d'identite, pour detecter une retouche par un tiers. */
    private String identite(Monitor monitor) {
        return monitor.getFirstName() + "|" + monitor.getLastName()
                + "|" + monitor.getEmail() + "|" + monitor.getPhone();
    }

    /** Renvoi d'un lien d'inscription depuis l'administration. */
    @Transactional
    public void resendInvitation(Long id, Monitor author) {
        Monitor monitor = requireManageable(id);
        accountService.invite(monitor, author);
    }

    @Transactional
    public void setEnabled(Long id, boolean enabled) {
        Monitor monitor = requireManageable(id);
        boolean avant = monitor.isEnabled();
        monitor.setEnabled(enabled);
        monitorRepository.save(monitor);

        // Un compte desactive est deconnecte : la ligne ne sera lue qu'a la
        // reactivation. Elle est ecrite quand meme, pour que l'historique soit
        // complet une fois l'acces rendu.
        if (avant != enabled) {
            journal.recordAdmin(monitor, enabled
                    ? "Votre compte a ete reactive."
                    : "Votre compte a ete desactive.");
        }
    }

    /**
     * Suppression d'un moniteur, sans jamais perdre son registre de présence.
     *
     * <p>Elle était refusée dès qu'il restait la moindre trace — et le refus
     * tombait sur la page d'erreur générale : on ne pouvait supprimer que des
     * comptes qui n'avaient jamais servi. Un compte sans trace part toujours
     * pour de bon ; un compte qui a servi est ARCHIVÉ — voir {@link #archiver}.
     * Le club le demande ainsi : l'élève part avec son registre, le moniteur
     * non, parce que le sien fait la paie.</p>
     */
    @Transactional
    public Resultat delete(Long id) {
        Monitor monitor = requireManageable(id);

        // Supprimer retire la personne de TOUS ses clubs. Un gérant ne décide
        // que du sien : s'il en reste un autre qu'il n'administre pas, le geste
        // juste est de retirer le moniteur de son club, depuis sa fiche — pas
        // de l'effacer chez les voisins.
        for (ClubMembership membership : monitor.getMemberships()) {
            if (!guard.canAccessClub(membership.getClubId())) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        monitor.getFullName() + " encadre aussi au club " + membership.getClub().getName()
                                + ", que vous n'administrez pas. Retirez-le de votre club depuis sa fiche, "
                                + "section « Ses clubs ».");
            }
        }

        // Un groupe ne peut pas rester avec un responsable parti — et le
        // moniteur a pu en tenir un dans chacun de ses clubs.
        for (ClubMembership membership : List.copyOf(monitor.getMemberships())) {
            releaseResponsibility(monitor, membership.getClub());
        }
        invitationRepository.deleteByMonitor(monitor);
        resetRepository.deleteByMonitor(monitor);

        if (!aLaisseDesTraces(monitor)) {
            // Un compte qui n'a jamais servi — créé par erreur, en double —
            // part pour de bon : il n'y a rien à conserver.
            monitorRepository.delete(monitor);
            return Resultat.SUPPRIME;
        }
        archiver(monitor);
        return Resultat.ARCHIVE;
    }

    /** Ce que la suppression a réellement fait, pour le dire à l'écran. */
    public enum Resultat { SUPPRIME, ARCHIVE }

    /**
     * La suppression d'un moniteur qui a servi.
     *
     * <h2>Ce qui part</h2>
     * Tout ce qui fait un compte en service : ses clubs et ses groupes, sa
     * connexion, son adresse e-mail — libérée, pour qu'un nouveau compte puisse
     * la reprendre —, son téléphone, sa photo, son rôle système. Il disparaît
     * de toutes les listes, puisque celles-ci passent par ses appartenances ou
     * écartent les comptes archivés.
     *
     * <h2>Ce qui reste, et pourquoi</h2>
     * Son registre de présence et ses durées prestées, avec ce qu'il faut pour
     * qu'ils se lisent encore : son nom, son adresse, son indemnité horaire et
     * son compte de versement. La paie et les conventions de volontariat
     * s'éditent parfois des mois plus tard, et une ligne de présence qui ne dit
     * plus qui a presté ne se paie pas. Les appels qu'il a validés, les élèves
     * qu'il a inscrits, les durées qu'il a corrigées gardent aussi leur auteur.
     */
    private void archiver(Monitor monitor) {
        monitor.getMemberships().clear();
        monitor.setActiveClubId(null);
        monitor.setEnabled(false);
        monitor.setSysadmin(false);
        monitor.setPasswordHash(null);
        monitor.setPhone(null);
        // Une adresse impossible, et propre à ce compte : la colonne est
        // obligatoire et unique, et « .invalid » est réservé à cet usage — rien
        // ne partira jamais vers elle.
        monitor.setEmail("archive-" + monitor.getId() + "@supprime.invalid");
        monitor.setArchivedAt(java.time.Instant.now());
        if (monitor.getPhotoUpdatedAt() != null) {
            jdbc.update("delete from monitor_photo where monitor_id = ?", monitor.getId());
            monitor.setPhotoUpdatedAt(null);
        }
        monitorRepository.save(monitor);
    }

    private void applyIdentity(MonitorForm form, Monitor monitor, String email) {
        monitor.setFirstName(form.getFirstName().trim());
        monitor.setLastName(form.getLastName().trim());
        monitor.setEmail(email);
        monitor.setPhone(form.getPhone() == null || form.getPhone().isBlank() ? null : form.getPhone().trim());
        monitor.setEnabled(form.isEnabled());

        // L'indemnite horaire engage de l'argent, et un moniteur ne fixe pas la
        // sienne. Elle n'a pas besoin d'une garde propre : create() et update()
        // passent tous deux par requireClubAccess(), qui n'admet qu'un gerant
        // du club ou un administrateur systeme. Le champ masque dans le gabarit
        // pour les autres est un confort d'affichage ; c'est cette garde-la qui
        // decide, et elle tient meme si le formulaire est envoye a la main.
        monitor.setHourlyRateCents(tauxEnCentimes(form.getHourlyRate()));

        // Le compte de versement, lui, n'est pas reserve aux gerants : la
        // personne le modifie aussi depuis son profil. Il passe par le meme
        // controle de forme partout — un compte accepte sur un ecran et refuse
        // sur l'autre serait une difference que rien n'expliquerait.
        try {
            monitor.setPayoutIban(fr.clubsportif.presences.domain.Iban.propre(form.getPayoutIban()));
        } catch (IllegalArgumentException e) {
            throw new org.springframework.web.server.ResponseStatusException(
                    org.springframework.http.HttpStatus.BAD_REQUEST, e.getMessage());
        }

        // L'adresse vit sur la personne, et la personne n'existe pas encore a
        // la creation : on la pose donc APRES ensureFor(), plus bas.

        // La personne est creee ou mise a jour EN DERNIER, et l'ordre compte.
        // Creee avant, elle serait ecrite en base avec un nom nul — la colonne
        // est obligatoire — et la creation echouerait. Creee ici, elle reprend
        // les valeurs que les accesseurs viennent de poser sur la fiche ; si
        // elle existait deja, ceux-ci l'ont deja mise a jour et l'appel ne fait
        // rien.
        personService.ensureFor(monitor);
        // L'adresse n'a de place ou aller qu'une fois la personne creee : elle
        // se pose donc ici, et jamais avant.
        String adresse = form.getAddress();
        monitor.setAddress(adresse == null || adresse.isBlank() ? null : adresse.trim());
        personService.propager(monitor.getPerson());
    }

    /**
     * « 6,50 » ou « 6.50 » vers 650 centimes ; vide vers null.
     *
     * <p>Null n'est pas zero : il dit « pas de taux fixe », et la convention
     * sort alors avec ses heures et sans montant — ce qui se voit et se
     * corrige. Un zero, lui, se lirait comme une decision de ne rien verser.</p>
     */
    private static Integer tauxEnCentimes(String saisi) {
        if (saisi == null || saisi.isBlank()) {
            return null;
        }
        // Une saisie fautive doit RAMENER SUR LE FORMULAIRE, pas sur une page
        // d'erreur : l'ecran d'enregistrement rattrape ResponseStatusException
        // et reaffiche la fiche telle qu'elle etait, message en tete. Laisser
        // filer l'IllegalArgumentException de Montants.centimes() sortait en
        // 500 et jetait tout ce qui venait d'etre tape.
        long centimes;
        try {
            centimes = fr.clubsportif.presences.domain.Montants.centimes(saisi);
        } catch (IllegalArgumentException e) {
            throw new org.springframework.web.server.ResponseStatusException(
                    org.springframework.http.HttpStatus.BAD_REQUEST,
                    "L'indemnité horaire se saisit en euros, par exemple 6,50.");
        }
        if (centimes < 0) {
            throw new org.springframework.web.server.ResponseStatusException(
                    org.springframework.http.HttpStatus.BAD_REQUEST,
                    "L'indemnité horaire ne peut pas être négative.");
        }
        return (int) centimes;
    }

    /**
     * Le grade d'un moniteur.
     *
     * <p>Il faut bien un endroit pour le saisir : la carte de la fiche eleve ne
     * sert qu'a ceux qui sont aussi inscrits, c'est-a-dire a presque personne
     * parmi les moniteurs. Sans cet ecran, la regle des jours reserves aux
     * ceintures noires n'aurait jamais rien eu a verifier.</p>
     *
     * <p>Le droit est celui qui vaut pour le reste de la fiche : administrer
     * l'un des clubs de la personne.</p>
     */
    @Transactional
    public Monitor setBelt(Long id, BeltCategory categorie, Belt grade, Monitor author) {
        Monitor monitor = requireManageable(id);
        personService.ensureFor(monitor);
        personService.setBelt(monitor.getPerson(), categorie, grade, author, null);
        return monitorRepository.save(monitor);
    }

    /** Role, groupe et statistiques : tout cela ne vaut que dans un club donne. */
    private void applyMembership(MonitorForm form, Monitor monitor, Club club) {
        ClubMembership membership = monitor.join(club);
        membership.setRole(clubRole(form.getRole()));
        membership.setStatsAllGroups(form.isStatsAllGroups());
        membership.setModuleCours(form.isModuleCours());
        assignGroup(membership, form.getGroupId(), club);

        // Les jours ou ce moniteur encadre dans ce club. Vide veut dire « tous
        // les jours du groupe », pour ne pas imposer une case dans un club qui
        // n'a qu'un seul jour. La repartition des eleves ne s'y applique pas :
        // on suit les cours, on ne les prend pas.
        membership.setDays(form.daysAsSet());
        verifierJoursReserves(membership, club, monitor);
    }

    /**
     * La regle des jours reserves aux ceintures noires.
     *
     * <h2>Il n'y a plus d'exception permanente</h2>
     * Une case « autorise a encadrer ces jours-la » existait ; elle disait
     * « cette personne encadre le mardi », alors que la regle du club dit
     * « elle encadre <em>ce</em> mardi-la ». Une derogation vaut pour une
     * seance, et se demande a la date voulue : voir {@code WeekdayPassService}.
     * Ici, on refuse simplement d'inscrire durablement un jour reserve sur le
     * rattachement de quelqu'un qui n'a pas le grade.
     *
     * <h2>Grade inconnu : on laisse passer</h2>
     * Bloquer sur une information manquante aurait exige un laissez-passer pour
     * des ceintures noires tant que les grades ne sont pas saisis, et vide la
     * regle de son sens avant qu'elle serve. L'appelant recupere un
     * avertissement par {@link #avertissementGrade}.
     */
    private void verifierJoursReserves(ClubMembership membership, Club club, Monitor monitor) {
        var joursExiges = club.blackBeltDaysAmong(membership.getDays());
        if (joursExiges.isEmpty() || monitor.isBlackBelt() || !monitor.hasBelt()) {
            return;
        }
        throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                "Encadrer le " + fr.clubsportif.presences.domain.TrainingDays.label(joursExiges)
                        + " demande la ceinture noire dans ce club, et " + monitor.getFullName()
                        + " est " + monitor.getBeltLabel().toLowerCase()
                        + ". Une seance isolee se couvre par un laissez-passer, "
                        + "demande par le moniteur et accorde a la date voulue.");
    }

    /**
     * Ce qu'il faut dire a l'ecran apres avoir enregistre, ou null. Le grade
     * manquant n'est pas une erreur : c'est une information a completer, et un
     * bandeau vaut mieux qu'un refus qui bloquerait la saisie pendant des mois.
     */
    @Transactional(readOnly = true)
    public String avertissementGrade(Monitor monitor, Club club) {
        ClubMembership membership = monitor.membershipIn(club);
        if (membership == null || club == null) {
            return null;
        }
        var joursExiges = club.blackBeltDaysAmong(membership.getDays());
        if (joursExiges.isEmpty() || monitor.hasBelt()) {
            return null;
        }
        return "Grade non renseigne pour " + monitor.getFullName()
                + " : encadrer le " + fr.clubsportif.presences.domain.TrainingDays.label(joursExiges)
                + " demande la ceinture noire dans ce club. Renseignez son grade.";
    }

    /**
     * Affecte le groupe d'une appartenance. Le groupe doit appartenir au club de
     * l'appartenance : sans cette verification, un administrateur pourrait
     * envoyer un moniteur dans le groupe d'un autre club.
     */
    // ------------------------------------------------------ auto-rattachement

    /**
     * Un club ouvert a l'auto-rattachement, avec ses groupes.
     *
     * @param sansGroupe vrai si l'administrateur est deja dans ce club sans groupe
     */
    public record SelfTarget(Club club, List<TrainingGroup> groupes, boolean sansGroupe) {
    }

    /**
     * Les clubs ou l'administrateur connecte peut se rattacher lui-meme : tous
     * pour un administrateur systeme, le sien pour un administrateur de club.
     */
    @Transactional(readOnly = true)
    public List<SelfTarget> selfTargets(Monitor monitor) {
        if (monitor == null || !monitor.isAdmin()) {
            return List.of();
        }
        List<SelfTarget> cibles = new ArrayList<>();
        for (Club club : clubRepository.findAllByOrderByNameAsc()) {
            if (!guard.canAccessClub(club.getId())) {
                continue;
            }
            ClubMembership membership = monitor.membershipIn(club);
            cibles.add(new SelfTarget(club,
                    groupRepository.findByClubAndActiveTrueOrderByNameAsc(club),
                    membership != null && membership.getGroup() == null));
        }
        return cibles;
    }

    /**
     * Un administrateur se rattache lui-meme a un club, avec ou sans groupe.
     *
     * <p>Ce chemin existe pour une situation precise : apres une remise a zero,
     * l'administrateur systeme survit seul, sans club ni groupe. Il devait
     * jusqu'ici passer par la fiche d'un groupe pour s'y ajouter en se cherchant
     * dans la liste des moniteurs « d'un autre club » — un detour que rien ne
     * signalait.</p>
     *
     * <p>Reserve aux administrateurs, et borne par
     * {@link AccessGuard#requireClubAccess} : un administrateur de club ne peut
     * se rattacher qu'au sien. Le role n'est jamais modifie ici — seulement le
     * club et le groupe.</p>
     */
    @Transactional
    public void selfAssign(Monitor monitor, Long clubId, Long groupId) {
        if (!monitor.isAdmin()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "Seul un administrateur peut modifier son propre rattachement");
        }
        guard.requireClubAccess(clubId);
        Club club = clubRepository.findById(clubId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Club introuvable"));

        boolean nouveau = !monitor.belongsTo(club.getId());
        ClubMembership membership = monitor.join(club);
        if (membership.getRole() == null) {
            membership.setRole(Role.MONITOR);
        }
        assignGroup(membership, groupId, club);

        // Le club choisi devient le club actif, sans quoi l'ecran continuerait
        // d'afficher l'ancien contexte et le rattachement paraitrait sans effet.
        monitor.setActiveClubId(club.getId());
        monitorRepository.save(monitor);

        TrainingGroup groupe = membership.getGroup();
        journal.recordOwn(monitor, groupe == null
                ? "Vous vous etes rattache au club " + club.getName() + ", sans groupe."
                : "Vous vous etes rattache au groupe " + groupe.getName()
                        + (nouveau ? " du club " + club.getName() : "") + ".");
    }

    private void assignGroup(ClubMembership membership, Long groupId, Club club) {
        TrainingGroup ancien = membership.getGroup();

        if (groupId == null) {
            // « Aucun groupe » alors qu'il en encadre d'autres : on refuse.
            //
            // Vider le rattachement en laissant les groupes supplementaires
            // produit l'etat le plus incoherent du modele — la personne encadre
            // le mardi, la feuille l'y attend, et l'application lui ouvre
            // « Vous n'etes rattache a aucun groupe » a la connexion, avec le
            // formulaire de demande de rattachement. removeFromGroup s'interdit
            // deja d'y arriver ; cette porte-ci ne doit pas y mener non plus.
            if (!membership.getExtraGroups().isEmpty()) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        "Ce moniteur encadre aussi " + nomsDesGroupes(membership.getExtraGroups())
                                + ". Retirez-le de ces groupes depuis leur fiche avant de le "
                                + "laisser sans groupe.");
            }
            detachFromGroup(membership);
            membership.setGroup(null);
            return;
        }

        TrainingGroup group = groupRepository.findById(groupId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Groupe introuvable"));
        if (group.getClub() == null || !group.getClub().getId().equals(club.getId())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Le groupe choisi n'appartient pas a ce club");
        }
        if (ancien != null && ancien.getId().equals(group.getId())) {
            return;
        }

        // Ce champ DESIGNE le rattachement ; il ne retire personne.
        //
        // Il remplacait le groupe : corriger un numero de telephone en
        // changeant « Groupe » au passage retirait la personne du dimanche,
        // sans un mot — le comportement meme que la table des groupes
        // supplementaires devait supprimer, encore vivant par cette porte. Et
        // choisir un groupe qu'elle encadrait deja « en plus » le posait deux
        // fois, une fois comme rattachement et une fois comme supplementaire.
        //
        // Desormais les deux se permutent : le nouveau quitte les groupes
        // supplementaires pour devenir le rattachement, l'ancien y prend sa
        // place. Rien ne se perd, rien ne se double. Retirer quelqu'un d'un
        // groupe se fait la ou c'est ecrit sur le bouton — la fiche du groupe.
        membership.getExtraGroups().removeIf(g -> groupId.equals(g.getId()));
        if (ancien != null) {
            membership.getExtraGroups().add(ancien);
        }
        membership.setGroup(group);
    }

    /** « Ados et Mardi soir », pour un message qui nomme ce dont il parle. */
    /**
     * Le groupe qui vient en premier par ordre alphabetique, ou null si la
     * collection est vide. Sert a promouvoir sans tirer au sort.
     */
    private TrainingGroup premierParNom(java.util.Collection<TrainingGroup> groupes) {
        TrainingGroup premier = null;
        for (TrainingGroup groupe : groupes) {
            if (premier == null) {
                premier = groupe;
                continue;
            }
            String a = groupe.getName() == null ? "" : groupe.getName();
            String b = premier.getName() == null ? "" : premier.getName();
            int ordre = a.compareToIgnoreCase(b);
            if (ordre < 0 || (ordre == 0 && idAvant(groupe, premier))) {
                premier = groupe;
            }
        }
        return premier;
    }

    /** Depart en cas de noms identiques : le plus ancien identifiant l'emporte. */
    private boolean idAvant(TrainingGroup candidat, TrainingGroup tenant) {
        if (candidat.getId() == null) {
            return false;
        }
        return tenant.getId() == null || candidat.getId() < tenant.getId();
    }

    private String nomsDesGroupes(java.util.Collection<TrainingGroup> groupes) {
        List<String> noms = new ArrayList<>();
        for (TrainingGroup groupe : groupes) {
            noms.add(groupe.getName());
        }
        // Meme raison que la promotion : un Set Hibernate n'a pas d'ordre, et
        // un message d'erreur qui enumere les groupes dans un ordre different a
        // chaque essai donne l'impression que quelque chose a bouge.
        noms.sort(java.util.Comparator.nullsLast(String::compareToIgnoreCase));
        if (noms.isEmpty()) {
            return "";
        }
        if (noms.size() == 1) {
            return noms.get(0);
        }
        return String.join(", ", noms.subList(0, noms.size() - 1))
                + " et " + noms.get(noms.size() - 1);
    }

    /** Un moniteur qui quitte un groupe ne peut pas en rester le responsable. */
    private void detachFromGroup(ClubMembership membership) {
        TrainingGroup previous = membership.getGroup();
        Monitor monitor = membership.getMonitor();
        if (previous != null
                && monitor != null
                && previous.getResponsibleMonitor() != null
                && previous.getResponsibleMonitor().getId().equals(monitor.getId())) {
            previous.setResponsibleMonitor(null);
            groupRepository.save(previous);
        }
    }

    /** Libere la responsabilite que le moniteur tenait dans les groupes d'un club. */
    private void releaseResponsibility(Monitor monitor, Club club) {
        if (club == null) {
            return;
        }
        for (TrainingGroup group : groupRepository.findByClubOrderByNameAsc(club)) {
            if (group.getResponsibleMonitor() != null
                    && group.getResponsibleMonitor().getId().equals(monitor.getId())) {
                group.setResponsibleMonitor(null);
                groupRepository.save(group);
            }
        }
    }

    /** SYSADMIN n'est pas un role de club : il est refuse ici. */
    private Role clubRole(Role role) {
        return role == null || role == Role.SYSADMIN ? Role.MONITOR : role;
    }

    private Club requireClub(Long clubId) {
        if (clubId == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Le club est obligatoire");
        }
        return clubRepository.findById(clubId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Club introuvable"));
    }

    /**
     * Agir sur un compte suppose administrer au moins un de ses clubs. Un compte
     * sans aucun club n'est joignable que par un administrateur systeme : personne
     * d'autre ne le revendique.
     */
    /**
     * Le garde a appliquer avant toute action sur un compte : c'est
     * {@link #requireSomeClubAccess} plus une regle que celui-ci ne portait pas.
     *
     * <h2>La faille qu'il ferme</h2>
     * {@code update} chargeait n'importe quel moniteur par son identifiant, puis
     * verifiait le club <em>envoye dans le formulaire</em>. Un gerant du club X
     * pouvait donc poster l'identifiant d'un compte d'un autre club — ou du
     * compte systeme — avec son propre club, et en reecrire l'adresse e-mail.
     * Un « mot de passe oublie » plus tard, il en avait la main. Le controle
     * portait sur A, l'action sur B.
     *
     * <h2>Le compte systeme est a part</h2>
     * Le compte d'amorcage appartient au premier club : {@code requireSomeClubAccess}
     * seul laisserait donc un gerant de ce club le modifier. Un administrateur
     * systeme ne se modifie que par un administrateur systeme.
     */
    public Monitor requireManageable(Long id) {
        Monitor monitor = require(id);
        requireSomeClubAccess(monitor);
        if (monitor.isSysadmin()) {
            guard.requireSysadmin();
        }
        return monitor;
    }

    /**
     * Ce compte est-il reference ailleurs que dans ses propres presences ?
     *
     * <p>Une seule requete, en SQL : les colonnes concernees vivent dans autant
     * de tables differentes, et autant de depots de plus dans ce service
     * auraient coute plus cher a lire qu'a ecrire.</p>
     *
     * <p><strong>Cette liste se complete a chaque nouvelle table qui reference
     * un moniteur.</strong> L'oublier ne se voit pas ici : cela se voit le jour
     * ou quelqu'un supprime un compte et recoit une violation de cle etrangere
     * en pleine figure. La liste reprend toutes les colonnes qui désignent un
     * moniteur sans « on delete » — relevées dans le catalogue de PostgreSQL,
     * et non de mémoire : la version précédente en oubliait six, dont les
     * propres présences du moniteur hors de cette requête.</p>
     *
     * <p>Elle décide désormais entre supprimer et archiver, et non plus entre
     * supprimer et refuser : un compte qui y figure est archivé.</p>
     */
    private boolean aLaisseDesTraces(Monitor monitor) {
        Long id = monitor.getId();
        Long compte = jdbc.queryForObject("""
                select (select count(*) from monitor_attendance
                         where monitor_id = ? or recorded_by_id = ? or minutes_corrected_by_id = ?)
                     + (select count(*) from student where created_by_id = ?)
                     + (select count(*) from student_attendance where recorded_by_id = ?)
                     + (select count(*) from training_session where validated_by_id = ?)
                     + (select count(*) from alert where target_monitor_id = ? or monitor_id = ?)
                     + (select count(*) from cours_seance where commentaire_by_id = ?)
                     + (select count(*) from invitation_token where created_by_id = ?)
                     + (select count(*) from fee_rate where created_by_id = ?)
                     + (select count(*) from opening_balance where created_by_id = ?)
                     + (select count(*) from survey where created_by_id = ?)
                     + (select count(*) from survey_response where monitor_id = ?)
                """, Long.class, id, id, id, id, id, id, id, id, id, id, id, id, id, id);
        return compte != null && compte > 0;
    }

    private void requireSomeClubAccess(Monitor monitor) {
        if (monitor.getMemberships().isEmpty()) {
            guard.requireSysadmin();
            return;
        }
        for (ClubMembership membership : monitor.getMemberships()) {
            if (guard.canAccessClub(membership.getClubId())) {
                return;
            }
        }
        throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Ce moniteur ne releve pas de votre club");
    }

    private String normalizeEmail(String email) {
        return email == null ? "" : email.trim().toLowerCase();
    }
}
