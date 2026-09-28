package fr.clubsportif.presences.service;

import fr.clubsportif.presences.domain.CashCategory;
import fr.clubsportif.presences.domain.CashDirection;
import fr.clubsportif.presences.domain.CashEntry;
import fr.clubsportif.presences.domain.Club;
import fr.clubsportif.presences.domain.ClubEvent;
import fr.clubsportif.presences.domain.ClubEventParticipant;
import fr.clubsportif.presences.domain.Monitor;
import fr.clubsportif.presences.domain.PaymentMethod;
import fr.clubsportif.presences.domain.Student;
import fr.clubsportif.presences.domain.TrainingGroup;
import fr.clubsportif.presences.repository.CashEntryRepository;
import fr.clubsportif.presences.repository.ClubEventParticipantRepository;
import fr.clubsportif.presences.repository.ClubEventRepository;
import fr.clubsportif.presences.repository.StudentRepository;
import fr.clubsportif.presences.security.AccessGuard;
import fr.clubsportif.presences.security.CurrentUser;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * Les stages et evenements ponctuels d'un club.
 *
 * <h2>Creer et tenir ne demandent pas les memes droits</h2>
 * Creer un stage, en fixer le prix, le supprimer ou en reporter la recette au
 * livre engage le club : c'est reserve aux gerants. Une fois le stage cree,
 * <strong>tout moniteur du club</strong> le tient : cocher les presents,
 * encaisser, ajouter quelqu'un qui se presente le jour meme. C'est celui qui
 * est sur le tapis qui fait l'appel, et il n'a pas a etre gerant pour cela.
 *
 * <h2>Un participant, deux formes</h2>
 * Un eleve du club — une fiche, un groupe, un historique — ou un nom libre pour
 * un visiteur. Creer une fiche d'eleve pour quelqu'un qui vient une fois
 * encombrerait les listes d'appel de gens qu'on ne reverra pas.
 */
@Service
public class ClubEventService {

    private final ClubEventRepository events;
    private final ClubEventParticipantRepository participants;
    private final StudentRepository students;
    private final CashEntryRepository cashEntries;
    private final ClubService clubService;
    private final CurrentUser currentUser;
    private final AccessGuard guard;

    public ClubEventService(ClubEventRepository events,
                            ClubEventParticipantRepository participants,
                            StudentRepository students,
                            CashEntryRepository cashEntries,
                            ClubService clubService,
                            CurrentUser currentUser,
                            AccessGuard guard) {
        this.events = events;
        this.participants = participants;
        this.students = students;
        this.cashEntries = cashEntries;
        this.clubService = clubService;
        this.currentUser = currentUser;
        this.guard = guard;
    }

    // ---------------------------------------------------------------- acces

    /** Tenir un stage : appartenir au club. Le sysadmin passe partout. */
    public void exigerAccesTenue(ClubEvent stage) {
        var principal = currentUser.requirePrincipal();
        if (principal.isSysadmin() || principal.belongsTo(stage.getClub().getId())) {
            return;
        }
        throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                "Ce stage appartient a un club dont vous n'etes pas membre");
    }

    /** Creer, modifier, supprimer, reporter au livre : etre gerant du club. */
    public void exigerAccesGestion(ClubEvent stage) {
        guard.requireClubAccess(stage.getClub().getId());
    }

    @Transactional(readOnly = true)
    public ClubEvent require(Long id) {
        return events.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Stage introuvable"));
    }

    // -------------------------------------------------------------- lecture

    @Transactional(readOnly = true)
    public List<ClubEvent> duClub(Long clubId) {
        return events.findByClub_IdOrderByEventDateDesc(clubId);
    }

    /** Les stages des clubs de la personne : la liste que voit un moniteur. */
    @Transactional(readOnly = true)
    public List<ClubEvent> lesMiens() {
        var principal = currentUser.requirePrincipal();
        if (principal.isSysadmin()) {
            return events.findAll(org.springframework.data.domain.Sort
                    .by(org.springframework.data.domain.Sort.Direction.DESC, "eventDate"));
        }
        List<Long> clubs = new ArrayList<>();
        for (var acces : principal.getClubs()) {
            clubs.add(acces.id());
        }
        return clubs.isEmpty() ? List.of() : events.findByClub_IdInOrderByEventDateDesc(clubs);
    }

    /** Le total encaisse : ce qui a ete coche « paye », montant par montant. */
    public long encaisseCents(ClubEvent stage) {
        long total = 0;
        for (ClubEventParticipant participant : stage.getParticipants()) {
            if (participant.isPaid()) {
                total += participant.duCents();
            }
        }
        return total;
    }

    // -------------------------------------------------- creation et edition

    @Transactional
    public ClubEvent enregistrer(Long id, Long clubId, String titre, LocalDate date,
                                 String lieu, long prixCents, String notes, Monitor auteur) {
        if (titre == null || titre.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Le stage a besoin d'un nom");
        }
        if (date == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Le stage a besoin d'une date");
        }
        if (prixCents < 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Un prix ne peut pas etre negatif");
        }

        ClubEvent stage;
        if (id == null) {
            guard.requireClubAccess(clubId);
            Club club = clubService.requireClub(clubId);
            stage = new ClubEvent();
            stage.setClub(club);
            stage.setCreatedAt(Instant.now());
            stage.setCreatedBy(auteur);
        } else {
            stage = require(id);
            exigerAccesGestion(stage);
            // Le club ne change pas : deplacer un stage d'un club a l'autre
            // emporterait ses participants et, s'il est reporte, sa recette.
        }
        stage.setTitle(titre.trim());
        stage.setEventDate(date);
        stage.setPlace(vide(lieu));
        stage.setNotes(vide(notes));
        stage.setFeeCents(prixCents);
        return events.save(stage);
    }

    @Transactional
    public String supprimer(Long id) {
        ClubEvent stage = require(id);
        exigerAccesGestion(stage);
        if (stage.isReporte()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Ce stage a une recette au livre. Effacez d'abord le mouvement "
                            + "correspondant, sinon le livre garderait une recette sans origine.");
        }
        String titre = stage.getTitle();
        events.delete(stage);
        return titre;
    }

    // --------------------------------------------------------- participants

    /** Ajoute les eleves actifs d'un groupe, sans doublonner ceux deja inscrits. */
    @Transactional
    public int ajouterGroupe(Long eventId, Long groupId) {
        ClubEvent stage = require(eventId);
        exigerAccesTenue(stage);
        TrainingGroup groupe = clubService.requireGroup(groupId);
        if (!groupe.getClub().getId().equals(stage.getClub().getId())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "Ce groupe n'appartient pas au club du stage");
        }
        int ajoutes = 0;
        for (Student eleve : students.findByGroupAndActiveTrueOrderByLastNameAscFirstNameAsc(groupe)) {
            if (participants.findByEvent_IdAndStudent_Id(eventId, eleve.getId()).isPresent()) {
                continue;
            }
            ClubEventParticipant participant = new ClubEventParticipant();
            participant.setEvent(stage);
            participant.setStudent(eleve);
            participants.save(participant);
            ajoutes++;
        }
        return ajoutes;
    }

    @Transactional
    public void ajouterExterieur(Long eventId, String nom) {
        ClubEvent stage = require(eventId);
        exigerAccesTenue(stage);
        if (nom == null || nom.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Le participant a besoin d'un nom");
        }
        ClubEventParticipant participant = new ClubEventParticipant();
        participant.setEvent(stage);
        participant.setExternalName(nom.trim());
        participants.save(participant);
    }

    @Transactional
    public void retirer(Long participantId) {
        ClubEventParticipant participant = requireParticipant(participantId);
        participants.delete(participant);
    }

    @Transactional
    public void presence(Long participantId, boolean present) {
        requireParticipant(participantId).setPresent(present);
    }

    @Transactional
    public void paiement(Long participantId, boolean paye) {
        requireParticipant(participantId).setPaid(paye);
    }

    /** Un montant propre a ce participant — tarif reduit, gratuite. Null : celui du stage. */
    @Transactional
    public void montant(Long participantId, Long centimes) {
        if (centimes != null && centimes < 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Un montant ne peut pas etre negatif");
        }
        requireParticipant(participantId).setAmountCents(centimes);
    }

    private ClubEventParticipant requireParticipant(Long id) {
        ClubEventParticipant participant = participants.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Participant introuvable"));
        exigerAccesTenue(participant.getEvent());
        return participant;
    }

    // ------------------------------------------------------------- le livre

    /**
     * Reporte l'encaisse du stage au livre du club, en une seule recette.
     *
     * <p>Une ligne par participant aurait rempli le livre de vingt mouvements de
     * quinze euros pour une seule journee. Le detail reste sur la feuille du
     * stage, qui dit qui a paye ; le livre dit ce qui est entre en caisse.</p>
     */
    @Transactional
    public CashEntry reporterAuLivre(Long eventId, Monitor auteur) {
        ClubEvent stage = require(eventId);
        exigerAccesGestion(stage);
        if (stage.isReporte()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "La recette de ce stage est deja au livre.");
        }
        long total = encaisseCents(stage);
        if (total <= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Rien a reporter : aucun participant n'est coche comme ayant paye.");
        }

        int payants = 0;
        for (ClubEventParticipant participant : stage.getParticipants()) {
            if (participant.isPaid()) {
                payants++;
            }
        }

        CashEntry recette = new CashEntry();
        recette.setClub(stage.getClub());
        recette.setDirection(CashDirection.RECETTE);
        // Un stage n'est pas une cotisation : la rubrique du modele legal qui
        // lui revient est « Autres recettes ». Le libelle porte le detail.
        recette.setCategory(CashCategory.AUTRES_RECETTES);
        recette.setEntryDate(stage.getEventDate());
        recette.setLabel(libelle(stage, payants));
        recette.setAmountCents(total);
        recette.setPaymentMethod(PaymentMethod.CAISSE);
        recette.setToClassify(false);
        recette.setCreatedAt(Instant.now());
        recette.setCreatedBy(auteur);
        CashEntry enregistree = cashEntries.save(recette);

        stage.setCashEntry(enregistree);
        events.save(stage);
        return enregistree;
    }

    private String libelle(ClubEvent stage, int payants) {
        String base = stage.getTitle() + " — " + payants + " participant(s)";
        return base.length() > 200 ? base.substring(0, 200) : base;
    }

    private static String vide(String valeur) {
        return valeur == null || valeur.isBlank() ? null : valeur.trim();
    }
}
