package fr.clubsportif.presences.service;

import fr.clubsportif.presences.domain.Club;
import fr.clubsportif.presences.domain.Durees;
import fr.clubsportif.presences.domain.Monitor;
import fr.clubsportif.presences.domain.MonitorAttendance;
import fr.clubsportif.presences.domain.MonitorPresence;
import fr.clubsportif.presences.repository.ClubRepository;
import fr.clubsportif.presences.repository.MonitorAttendanceRepository;
import fr.clubsportif.presences.repository.MonitorRepository;
import fr.clubsportif.presences.security.AccessGuard;
import fr.clubsportif.presences.security.CurrentUser;
import fr.clubsportif.presences.security.MonitorPrincipal;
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
 * Les jours de presence d'un moniteur, et la duree de chacun.
 *
 * <h2>Une seule autorite, deux portes</h2>
 * Qui peut corriger une duree ? {@link AccessGuard#canRecordDuration} le dit
 * deja pour la feuille d'appel : l'administrateur du club, ou le responsable du
 * groupe. C'est la meme regle ici, ligne par ligne — et c'est pour cela qu'elle
 * n'est ecrite qu'une fois. Deux ecrans y menent, l'administration et
 * « Mes moniteurs », mais ils demandent la meme chose au meme endroit.
 *
 * <p>Consequence utile : un responsable de groupe voit les seances de
 * <strong>son</strong> groupe et rien d'autre, y compris sur la fiche d'un
 * moniteur qui encadre aussi ailleurs. Filtrer l'affichage et l'ecriture avec le
 * meme predicat evite l'ecran qui montre ce qu'il refusera d'enregistrer.</p>
 *
 * <h2>Pourquoi cette porte existe</h2>
 * Sur la feuille d'appel, la duree se saisit tant que la seance est ouverte et
 * part avec la validation : cette regle protege l'appel des eleves. Mais la paie
 * se prepare en fin de mois, sur des seances validees depuis longtemps, et c'est
 * la qu'on decouvre qu'un moniteur a oublie d'encoder son heure et demie.
 * Rouvrir l'appel reste possible et reste le geste normal quand il y a autre
 * chose a corriger ; cet ecran ne touche <strong>que</strong> la duree.
 *
 * <h2>Une correction laisse une trace</h2>
 * Le temps preste sert a calculer une paie. « Pourquoi ai-je ete paye deux
 * heures et pas trois » doit avoir une reponse : qui a corrige, et quand.
 */
@Service
public class PrestationService {

    private final MonitorAttendanceRepository attendances;
    private final MonitorRepository monitors;
    private final ClubRepository clubs;
    private final CurrentUser currentUser;
    private final AccessGuard guard;

    public PrestationService(MonitorAttendanceRepository attendances,
                             MonitorRepository monitors,
                             ClubRepository clubs,
                             CurrentUser currentUser,
                             AccessGuard guard) {
        this.attendances = attendances;
        this.monitors = monitors;
        this.clubs = clubs;
        this.currentUser = currentUser;
        this.guard = guard;
    }

    // ------------------------------------------------------------ mes moniteurs

    /** Un moniteur, et ce qu'on sait deja de ses prestations sur la periode. */
    public record Encadrant(Monitor moniteur, String groupe, int seances,
                            int minutes, int sansDuree) {

        public Monitor getMoniteur() {
            return moniteur;
        }

        public String getGroupe() {
            return groupe;
        }

        public int getSeances() {
            return seances;
        }

        public int getSansDuree() {
            return sansDuree;
        }

        public String getTotal() {
            return Durees.label(minutes);
        }
    }

    /**
     * Les moniteurs sur lesquels la personne connectee peut agir.
     *
     * <p>Deduits des seances qu'elle a le droit de corriger, et non d'une liste
     * de clubs ou de groupes : c'est exactement la population que l'ecran
     * suivant lui laissera modifier, et elle ne peut donc pas y trouver
     * quelqu'un qu'elle ne pourra pas toucher.</p>
     */
    @Transactional(readOnly = true)
    public List<Encadrant> mesMoniteurs(LocalDate debut, LocalDate fin) {
        List<Long> clubIds = new ArrayList<>();
        for (Club club : clubs.findAllByOrderByNameAsc()) {
            clubIds.add(club.getId());
        }
        if (clubIds.isEmpty()) {
            return List.of();
        }

        Map<Long, List<MonitorAttendance>> parPersonne = new LinkedHashMap<>();
        for (MonitorAttendance ligne : attendances.deLaPeriode(clubIds, debut, fin)) {
            if (!guard.canRecordDuration(ligne.getSession().getGroup().getId())) {
                continue;
            }
            parPersonne.computeIfAbsent(ligne.getMonitor().getId(), k -> new ArrayList<>())
                    .add(ligne);
        }

        List<Encadrant> resultat = new ArrayList<>();
        for (List<MonitorAttendance> lignes : parPersonne.values()) {
            int minutes = 0;
            int sansDuree = 0;
            for (MonitorAttendance ligne : lignes) {
                if (ligne.getMinutes() == null) {
                    sansDuree++;
                } else {
                    minutes += ligne.getMinutes();
                }
            }
            Monitor moniteur = lignes.get(0).getMonitor();
            resultat.add(new Encadrant(moniteur,
                    moniteur.getGroup() == null ? null : moniteur.getGroup().getName(),
                    lignes.size(), minutes, sansDuree));
        }
        return resultat;
    }

    // ------------------------------------------------------ la fiche d'un moniteur

    /** Les jours d'un moniteur sur la periode, et son total. */
    public record Fiche(Monitor moniteur, List<MonitorAttendance> jours,
                        int minutes, int sansDuree) {

        public Monitor getMoniteur() {
            return moniteur;
        }

        public List<MonitorAttendance> getJours() {
            return jours;
        }

        public int getSansDuree() {
            return sansDuree;
        }

        public String getTotal() {
            return Durees.label(minutes);
        }

        /** Des heures en nombre : c'est ce qu'on multiplie par un taux. */
        public String getHeures() {
            return String.format(java.util.Locale.FRENCH, "%.2f", minutes / 60.0);
        }
    }

    /**
     * Les jours de presence d'un moniteur, limites a ce que le lecteur peut
     * corriger.
     *
     * <p>Un moniteur qui encadre dans deux clubs a des seances dans les deux ;
     * le responsable d'un groupe ne voit ici que les siennes. Montrer les autres
     * en lecture seule aurait donne un ecran a deux regimes, ou l'on ne sait plus
     * ce qu'on peut toucher.</p>
     */
    @Transactional(readOnly = true)
    public Fiche fiche(Long monitorId, LocalDate debut, LocalDate fin) {
        Monitor moniteur = monitors.findById(monitorId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "Moniteur introuvable"));

        List<Long> clubIds = new ArrayList<>();
        for (Club club : clubs.findAllByOrderByNameAsc()) {
            clubIds.add(club.getId());
        }

        List<MonitorAttendance> jours = new ArrayList<>();
        int minutes = 0;
        int sansDuree = 0;
        for (MonitorAttendance ligne : attendances.deLaPeriode(clubIds, debut, fin)) {
            if (!ligne.getMonitor().getId().equals(monitorId)) {
                continue;
            }
            if (!guard.canRecordDuration(ligne.getSession().getGroup().getId())) {
                continue;
            }
            jours.add(ligne);
            if (ligne.getMinutes() == null) {
                sansDuree++;
            } else {
                minutes += ligne.getMinutes();
            }
        }

        // Rien de visible : on refuse, sans distinguer.
        //
        // La condition portait un « et » de trop — « et si en plus vous
        // n'encadrez rien du tout ». Elle interrogeait donc le LECTEUR, pas la
        // personne demandee : tout administrateur, tout responsable de groupe,
        // passait le test et obtenait une fiche vide portant en en-tete le nom
        // d'un moniteur dont il ne repond d'aucune seance. Il suffisait de faire
        // defiler les identifiants pour lire l'annuaire de l'organisation.
        if (jours.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "Vous ne repondez d'aucune seance de ce moniteur sur cette periode");
        }

        // Les jours dans l'ordre du calendrier : c'est une feuille de temps
        // qu'on relit, pas un classement.
        jours.sort((a, b) -> a.getSession().getDate().compareTo(b.getSession().getDate()));
        return new Fiche(moniteur, jours, minutes, sansDuree);
    }

    /** La personne encadre-t-elle au moins un groupe dont elle repond ? */
    @Transactional(readOnly = true)
    public boolean peutQuelqueChose() {
        MonitorPrincipal me = currentUser.principal().orElse(null);
        if (me == null) {
            return false;
        }
        if (me.isAdminSomewhere()) {
            return true;
        }
        for (MonitorPrincipal.ClubAccess acces : me.getClubs()) {
            // Tous les groupes encadres : celui dont on repond n'est pas
            // forcement le rattachement.
            for (Long groupe : acces.groupIds()) {
                if (guard.canRecordDuration(groupe)) {
                    return true;
                }
            }
        }
        return false;
    }

    // ------------------------------------------------------------- correction

    /**
     * Corrige les durees envoyees d'un coup.
     *
     * <p>Tout ou rien : une saisie fautive n'en enregistre aucune et le message
     * dit laquelle. Enregistrer les bonnes et taire les mauvaises laisserait une
     * feuille de paie a moitie corrigee, sans que personne sache lesquelles
     * manquent.</p>
     *
     * @return le nombre de lignes reellement modifiees
     */
    @Transactional
    public int corriger(Long[] identifiants, String[] durees, Monitor auteur) {
        if (identifiants == null || identifiants.length == 0) {
            return 0;
        }

        // Tout lire et tout verifier avant d'ecrire quoi que ce soit.
        List<MonitorAttendance> lignes = new ArrayList<>();
        List<Integer> voulues = new ArrayList<>();
        for (int i = 0; i < identifiants.length; i++) {
            MonitorAttendance ligne = attendances.findById(identifiants[i])
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                            "Prestation introuvable"));
            // La meme regle que la feuille d'appel : administrateur du club, ou
            // responsable du groupe. Ecrite une fois, elle ne peut pas diverger
            // entre les deux ecrans qui menent ici.
            guard.requireRecordDuration(ligne.getSession().getGroup().getId());

            String saisie = durees == null || i >= durees.length ? null : durees[i];
            try {
                voulues.add(Durees.minutes(saisie));
            } catch (IllegalArgumentException e) {
                throw new IllegalArgumentException(
                        ligne.getSession().getDate() + " : " + e.getMessage());
            }
            lignes.add(ligne);
        }

        int modifiees = 0;
        for (int i = 0; i < lignes.size(); i++) {
            MonitorAttendance ligne = lignes.get(i);
            Integer voulue = voulues.get(i);
            // Rien n'a change : on n'ecrit pas, et surtout on ne pose pas une
            // trace de correction sur une ligne que personne n'a touchee.
            if (java.util.Objects.equals(ligne.getMinutes(), voulue)) {
                continue;
            }
            ligne.setMinutes(voulue);
            // Meme regle que la feuille d'appel : des heures forcees present.
            if (voulue != null && voulue > 0 && ligne.getStatus() != MonitorPresence.PRESENT) {
                ligne.setStatus(MonitorPresence.PRESENT);
            }
            ligne.setMinutesCorrectedBy(auteur);
            ligne.setMinutesCorrectedAt(Instant.now());
            attendances.save(ligne);
            modifiees++;
        }
        return modifiees;
    }
}
