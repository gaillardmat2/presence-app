package fr.clubsportif.presences.service;

import fr.clubsportif.presences.domain.*;
import fr.clubsportif.presences.repository.*;
import fr.clubsportif.presences.security.AccessGuard;
import fr.clubsportif.presences.web.form.MonitorForm;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

/**
 * Gestion des moniteurs depuis l'administration.
 * Regles : un moniteur appartient a un seul club et a au plus un groupe ;
 * les administrateurs sont choisis parmi les moniteurs existants.
 */
@Service
public class MonitorService {

    private final MonitorRepository monitorRepository;
    private final ClubRepository clubRepository;
    private final TrainingGroupRepository groupRepository;
    private final InvitationTokenRepository invitationRepository;
    private final PasswordResetTokenRepository resetRepository;
    private final MonitorAttendanceRepository monitorAttendanceRepository;
    private final AccountService accountService;
    private final AccessGuard guard;
    private final AccountJournal journal;

    public MonitorService(MonitorRepository monitorRepository,
                          ClubRepository clubRepository,
                          TrainingGroupRepository groupRepository,
                          InvitationTokenRepository invitationRepository,
                          PasswordResetTokenRepository resetRepository,
                          MonitorAttendanceRepository monitorAttendanceRepository,
                          AccountService accountService,
                          AccessGuard guard,
                          AccountJournal journal) {
        this.monitorRepository = monitorRepository;
        this.clubRepository = clubRepository;
        this.groupRepository = groupRepository;
        this.invitationRepository = invitationRepository;
        this.resetRepository = resetRepository;
        this.monitorAttendanceRepository = monitorAttendanceRepository;
        this.accountService = accountService;
        this.guard = guard;
        this.journal = journal;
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

    @Transactional(readOnly = true)
    public List<Monitor> ofGroup(TrainingGroup group) {
        return monitorRepository.findByGroupOrderByLastNameAscFirstNameAsc(group);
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
        Club club = clubRepository.findById(form.getClubId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Club introuvable"));

        Monitor monitor = new Monitor();
        monitor.setClub(club);
        apply(form, monitor, email);
        monitorRepository.save(monitor);

        if (form.isSendInvitation()) {
            accountService.invite(monitor, author);
        }
        return monitor;
    }

    @Transactional
    public Monitor update(Long id, MonitorForm form) {
        Monitor monitor = require(id);
        guard.requireClubAccess(monitor.getClub().getId());

        String email = normalizeEmail(form.getEmail());
        if (!email.equalsIgnoreCase(monitor.getEmail()) && monitorRepository.existsByEmailIgnoreCase(email)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Un compte utilise deja cette adresse e-mail");
        }
        if (form.getClubId() != null && !form.getClubId().equals(monitor.getClub().getId())) {
            guard.requireClubAccess(form.getClubId());
            Club club = clubRepository.findById(form.getClubId())
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Club introuvable"));
            monitor.setClub(club);
            monitor.setGroup(null);
        }
        String identiteAvant = identite(monitor);
        apply(form, monitor, email);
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

    /** Empreinte des champs d'identite, pour detecter une retouche par un tiers. */
    private String identite(Monitor monitor) {
        return monitor.getFirstName() + "|" + monitor.getLastName()
                + "|" + monitor.getEmail() + "|" + monitor.getPhone();
    }

    /** Renvoi d'un lien d'inscription depuis l'administration. */
    @Transactional
    public void resendInvitation(Long id, Monitor author) {
        Monitor monitor = require(id);
        guard.requireClubAccess(monitor.getClub().getId());
        accountService.invite(monitor, author);
    }

    @Transactional
    public void setEnabled(Long id, boolean enabled) {
        Monitor monitor = require(id);
        guard.requireClubAccess(monitor.getClub().getId());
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
     * Suppression. Refusee si le moniteur a deja des pointages : on desactive
     * son compte a la place, pour ne pas casser l'historique.
     */
    @Transactional
    public void delete(Long id) {
        Monitor monitor = require(id);
        guard.requireClubAccess(monitor.getClub().getId());

        if (!monitorAttendanceRepository.findByMonitorOrderBySession_DateDesc(monitor).isEmpty()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Ce moniteur a un historique de presence. Desactivez son compte plutot que de le supprimer.");
        }
        // Un groupe ne peut pas rester avec un responsable supprime.
        for (TrainingGroup group : groupRepository.findByClubOrderByNameAsc(monitor.getClub())) {
            if (group.getResponsibleMonitor() != null && group.getResponsibleMonitor().getId().equals(monitor.getId())) {
                group.setResponsibleMonitor(null);
                groupRepository.save(group);
            }
        }
        invitationRepository.deleteByMonitor(monitor);
        resetRepository.deleteByMonitor(monitor);
        monitorRepository.delete(monitor);
    }

    private void apply(MonitorForm form, Monitor monitor, String email) {
        monitor.setFirstName(form.getFirstName().trim());
        monitor.setLastName(form.getLastName().trim());
        monitor.setEmail(email);
        monitor.setPhone(form.getPhone() == null || form.getPhone().isBlank() ? null : form.getPhone().trim());
        monitor.setRole(form.getRole() == null ? Role.MONITOR : form.getRole());
        monitor.setEnabled(form.isEnabled());
        monitor.setStatsAllGroups(form.isStatsAllGroups());

        if (form.getGroupId() == null) {
            detachFromGroup(monitor);
            monitor.setGroup(null);
        } else {
            TrainingGroup group = groupRepository.findById(form.getGroupId())
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Groupe introuvable"));
            if (!group.getClub().getId().equals(monitor.getClub().getId())) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        "Le groupe choisi n'appartient pas au club du moniteur");
            }
            if (monitor.getGroup() != null && !monitor.getGroup().getId().equals(group.getId())) {
                detachFromGroup(monitor);
            }
            monitor.setGroup(group);
        }
    }

    /** Un moniteur qui quitte un groupe ne peut pas en rester le responsable. */
    private void detachFromGroup(Monitor monitor) {
        TrainingGroup previous = monitor.getGroup();
        if (previous != null
                && previous.getResponsibleMonitor() != null
                && previous.getResponsibleMonitor().getId().equals(monitor.getId())) {
            previous.setResponsibleMonitor(null);
            groupRepository.save(previous);
        }
    }

    private String normalizeEmail(String email) {
        return email == null ? "" : email.trim().toLowerCase();
    }
}
