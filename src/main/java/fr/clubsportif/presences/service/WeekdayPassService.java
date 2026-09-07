package fr.clubsportif.presences.service;

import fr.clubsportif.presences.domain.Monitor;
import fr.clubsportif.presences.domain.PassStatus;
import fr.clubsportif.presences.domain.TrainingGroup;
import fr.clubsportif.presences.domain.WeekdayPass;
import fr.clubsportif.presences.repository.MonitorRepository;
import fr.clubsportif.presences.repository.WeekdayPassRepository;
import fr.clubsportif.presences.security.AccessGuard;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/**
 * Les laissez-passer : encadrer une seance d'un jour reserve aux ceintures
 * noires, une fois, a une date.
 *
 * <h2>Deux gestes, deux personnes</h2>
 * Le moniteur demande — il est celui qui sait qu'on lui a demande de remplacer.
 * Un administrateur du club accorde ou refuse. Personne ne s'autorise soi-meme,
 * et c'est tout l'objet de la regle.
 *
 * <h2>La lecture suit l'autorisation</h2>
 * Un laissez-passer accorde ouvre la feuille d'appel de cette seance, et elle
 * seule. C'est la moitie de la regle qui porte sur la consultation, et celle
 * qu'une case permanente ne pouvait pas exprimer.
 */
@Service
public class WeekdayPassService {

    private final WeekdayPassRepository repository;
    private final MonitorRepository monitorRepository;
    private final AccessGuard guard;
    private final AccountJournal journal;

    public WeekdayPassService(WeekdayPassRepository repository,
                              MonitorRepository monitorRepository,
                              AccessGuard guard,
                              AccountJournal journal) {
        this.repository = repository;
        this.monitorRepository = monitorRepository;
        this.guard = guard;
        this.journal = journal;
    }

    // -------------------------------------------------------------- lecture

    /**
     * Ce moniteur peut-il encadrer cette seance-la ?
     *
     * <p>Lue a chaque ouverture de feuille d'appel sur un jour reserve : elle
     * doit donc etre bon marche, et elle l'est — une ligne, par cle unique.</p>
     */
    @Transactional(readOnly = true)
    public boolean isGranted(Monitor monitor, TrainingGroup group, LocalDate date) {
        if (monitor == null || group == null || date == null) {
            return false;
        }
        return repository.findByMonitorAndGroupAndSessionDate(monitor, group, date)
                .map(WeekdayPass::isGranted)
                .orElse(false);
    }

    @Transactional(readOnly = true)
    public WeekdayPass find(Monitor monitor, TrainingGroup group, LocalDate date) {
        return repository.findByMonitorAndGroupAndSessionDate(monitor, group, date).orElse(null);
    }

    /** Les demandes en attente d'un club. */
    @Transactional(readOnly = true)
    public List<WeekdayPass> pending(Long clubId) {
        return repository.findByClubAndStatus(clubId, PassStatus.DEMANDE);
    }

    /** L'historique d'un moniteur : ses demandes, accordees ou non. */
    @Transactional(readOnly = true)
    public List<WeekdayPass> ofMonitor(Monitor monitor) {
        return repository.findByMonitorOrderBySessionDateDesc(monitor);
    }

    // ------------------------------------------------------------- demandes

    /**
     * Demande d'un moniteur pour une seance.
     *
     * <p>Redemander une seance deja demandee ne cree pas de doublon : la demande
     * existante est reprise. Deux lignes pour la meme question donneraient deux
     * reponses possibles, et l'une des deux serait fausse.</p>
     */
    @Transactional
    public WeekdayPass request(Monitor monitor, TrainingGroup group, LocalDate date, String motif) {
        WeekdayPass existant = find(monitor, group, date);
        if (existant != null && existant.isGranted()) {
            return existant;
        }

        WeekdayPass demande = existant == null ? new WeekdayPass() : existant;
        demande.setMonitor(monitor);
        demande.setGroup(group);
        demande.setSessionDate(date);
        demande.setStatus(PassStatus.DEMANDE);
        demande.setReason(motif == null || motif.isBlank() ? null : motif.trim());
        demande.setRequestedAt(Instant.now());
        demande.setDecidedAt(null);
        demande.setDecidedBy(null);
        demande.setDecisionNote(null);
        repository.save(demande);

        // Les administrateurs du club sont prevenus sous la cloche : une demande
        // que personne ne voit est une demande refusee par le silence.
        for (Monitor admin : administrateurs(group)) {
            journal.recordAdmin(admin, monitor.getFullName() + " demande un laissez-passer pour la seance du "
                    + date + " (" + group.getName() + ").");
        }
        return demande;
    }

    /** Accord ou refus. Reserve a un administrateur du club du groupe. */
    @Transactional
    public WeekdayPass decide(Long id, boolean accorde, String note, Monitor decideur) {
        WeekdayPass demande = repository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Demande introuvable"));
        guard.requireClubAccess(demande.getGroup().getClub().getId());

        demande.setStatus(accorde ? PassStatus.ACCORDE : PassStatus.REFUSE);
        demande.setDecidedAt(Instant.now());
        demande.setDecidedBy(decideur);
        demande.setDecisionNote(note == null || note.isBlank() ? null : note.trim());
        repository.save(demande);

        journal.recordAdmin(demande.getMonitor(), accorde
                ? "Votre laissez-passer pour la seance du " + demande.getSessionDate()
                        + " (" + demande.getGroup().getName() + ") est accorde."
                : "Votre demande de laissez-passer pour la seance du " + demande.getSessionDate()
                        + " (" + demande.getGroup().getName() + ") est refusee.");
        return demande;
    }

    private List<Monitor> administrateurs(TrainingGroup group) {
        return monitorRepository.findByClubAndRoleInOrderByLastNameAsc(group.getClub(),
                List.of(fr.clubsportif.presences.domain.Role.CLUB_ADMIN,
                        fr.clubsportif.presences.domain.Role.SYSADMIN));
    }
}
