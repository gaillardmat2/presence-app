package fr.clubsportif.presences.security;

import fr.clubsportif.presences.domain.Club;
import fr.clubsportif.presences.domain.Monitor;
import fr.clubsportif.presences.domain.Student;
import fr.clubsportif.presences.domain.TrainingGroup;
import fr.clubsportif.presences.repository.StudentRepository;
import fr.clubsportif.presences.repository.TrainingGroupRepository;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;

/**
 * Regles d'acces metier, appelees explicitement par les services et les
 * controleurs. Regle de base : un moniteur ne voit que son groupe ; un
 * administrateur voit tout son club ; un sysadmin voit tous les clubs.
 */
@Component("guard")
public class AccessGuard {

    private final CurrentUser currentUser;
    private final TrainingGroupRepository groupRepository;
    private final StudentRepository studentRepository;

    public AccessGuard(CurrentUser currentUser,
                       TrainingGroupRepository groupRepository,
                       StudentRepository studentRepository) {
        this.currentUser = currentUser;
        this.groupRepository = groupRepository;
        this.studentRepository = studentRepository;
    }

    /** Acces en lecture et en pointage sur un groupe. */
    public boolean canAccessGroup(Long groupId) {
        if (groupId == null) {
            return false;
        }
        MonitorPrincipal principal = currentUser.principal().orElse(null);
        if (principal == null) {
            return false;
        }
        if (principal.isSysadmin()) {
            return true;
        }
        TrainingGroup group = groupRepository.findById(groupId).orElse(null);
        if (group == null) {
            return false;
        }
        Club club = group.getClub();
        boolean sameClub = club != null && club.getId().equals(principal.getClubId());
        if (principal.isAdmin()) {
            return sameClub;
        }
        return sameClub && groupId.equals(principal.getGroupId());
    }

    /** Meme regle, mais leve une 403 au lieu de renvoyer false. */
    public void requireGroupAccess(Long groupId) {
        if (!canAccessGroup(groupId)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Ce groupe ne vous est pas accessible");
        }
    }

    public boolean canAccessStudent(Long studentId) {
        Student student = studentRepository.findById(studentId).orElse(null);
        return student != null && canAccessGroup(student.getGroup().getId());
    }

    public void requireStudentAccess(Long studentId) {
        if (!canAccessStudent(studentId)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Cet eleve ne vous est pas accessible");
        }
    }

    /** Un administrateur de club ne sort pas de son club, un sysadmin oui. */
    public boolean canAccessClub(Long clubId) {
        MonitorPrincipal principal = currentUser.principal().orElse(null);
        if (principal == null || clubId == null) {
            return false;
        }
        return principal.isSysadmin() || clubId.equals(principal.getClubId());
    }

    public void requireClubAccess(Long clubId) {
        if (!canAccessClub(clubId)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Ce club ne vous est pas accessible");
        }
    }

    public void requireSysadmin() {
        MonitorPrincipal principal = currentUser.principal().orElse(null);
        if (principal == null || !principal.isSysadmin()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Reserve a l'administrateur systeme");
        }
    }

    /**
     * Le moniteur connecte est le responsable de ce groupe.
     *
     * Dans les ecrans moniteur, la modification d'une fiche eleve lui est
     * reservee : les autres moniteurs du groupe inscrivent et retirent des
     * eleves, mais la tenue des coordonnees releve du responsable.
     */
    public boolean isResponsibleFor(Long groupId) {
        MonitorPrincipal principal = currentUser.principal().orElse(null);
        return principal != null
                && groupId != null
                && groupId.equals(principal.getGroupId())
                && principal.isGroupResponsible();
    }

    public void requireGroupResponsible(Long groupId) {
        if (!isResponsibleFor(groupId)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "Seul le moniteur responsable du groupe peut modifier une fiche eleve");
        }
    }

    /**
     * Affectation d'un eleve a un groupe. Deux cas legitimes :
     *   - un administrateur, dans les limites de son club (regle existante) ;
     *   - le moniteur responsable, qui peut transferer un eleve vers un autre
     *     groupe de son propre club.
     */
    public void requireGroupAssignment(Long targetGroupId) {
        if (canAccessGroup(targetGroupId)) {
            return;
        }
        MonitorPrincipal principal = currentUser.principal().orElse(null);
        if (principal != null && principal.isGroupResponsible() && targetGroupId != null) {
            TrainingGroup target = groupRepository.findById(targetGroupId).orElse(null);
            Club club = target == null ? null : target.getClub();
            if (club != null && club.getId().equals(principal.getClubId())) {
                return;
            }
        }
        throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                "Ce groupe d'accueil ne vous est pas accessible");
    }

    /** Statistiques de tous les groupes : par le role, ou par designation. */
    public boolean canSeeAllStatistics() {
        MonitorPrincipal principal = currentUser.principal().orElse(null);
        return principal != null && principal.canSeeAllStatistics();
    }

    /**
     * Statistiques d'un groupe : le sien, ou n'importe lequel de son club pour
     * qui en a recu l'acces. C'est de la lecture seule et agregee, la regle est
     * donc plus large que pour la modification des fiches.
     */
    public void requireStatisticsAccess(Long groupId) {
        MonitorPrincipal principal = currentUser.principal().orElse(null);
        if (principal == null || groupId == null) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Statistiques inaccessibles");
        }
        if (groupId.equals(principal.getGroupId())) {
            return;
        }
        if (principal.canSeeAllStatistics()) {
            TrainingGroup group = groupRepository.findById(groupId).orElse(null);
            Club club = group == null ? null : group.getClub();
            if (club != null && (principal.isSysadmin() || club.getId().equals(principal.getClubId()))) {
                return;
            }
        }
        throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                "Les statistiques de ce groupe ne vous sont pas accessibles");
    }

    /**
     * Hors interface d'administration, meme un administrateur est limite a son
     * propre groupe : c'est la regle 7 du cahier des charges.
     */
    public void requireOwnGroup(Long groupId) {
        MonitorPrincipal principal = currentUser.principal().orElse(null);
        if (principal == null || groupId == null || !groupId.equals(principal.getGroupId())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "Hors de l'administration, vous n'agissez que sur votre propre groupe");
        }
    }

    /**
     * Rouvrir un appel deja valide.
     *
     * Trois profils y ont droit, et un seul en est exclu : le sysadmin sur tous
     * les clubs, l'administrateur sur les groupes du sien, le moniteur
     * responsable sur son groupe. Un moniteur ordinaire du groupe, non — il a
     * saisi l'appel, il n'a pas a decider seul de le defaire.
     *
     * La regle se compose de deux verifications deja existantes : l'acces au
     * groupe donne la portee, le role ou la responsabilite donnent le droit.
     */
    /**
     * Encoder le temps preste par un moniteur : l'administrateur systeme,
     * l'administrateur du club, et le moniteur responsable du groupe.
     *
     * <p>La regle coincide aujourd'hui avec celle de la reouverture, mais elle
     * porte son propre nom : ce sont deux decisions distinctes, et faire evoluer
     * l'une ne doit pas deplacer l'autre en silence.</p>
     */
    public boolean canRecordDuration(Long groupId) {
        MonitorPrincipal principal = currentUser.principal().orElse(null);
        if (principal == null || !canAccessGroup(groupId)) {
            return false;
        }
        return principal.isAdmin() || isResponsibleFor(groupId);
    }

    public void requireRecordDuration(Long groupId) {
        if (!canRecordDuration(groupId)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "Seul un administrateur ou le moniteur responsable du groupe "
                            + "peut encoder un temps preste");
        }
    }

    public boolean canReopen(Long groupId) {
        MonitorPrincipal principal = currentUser.principal().orElse(null);
        if (principal == null || !canAccessGroup(groupId)) {
            return false;
        }
        return principal.isAdmin() || isResponsibleFor(groupId);
    }

    public void requireReopen(Long groupId) {
        if (!canReopen(groupId)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "Seuls un administrateur ou le moniteur responsable peuvent rouvrir un appel");
        }
    }

    /**
     * Corriger une seule ligne d'un appel deja valide, sans le rouvrir.
     *
     * Reserve a l'administrateur systeme : c'est une retouche d'archive, elle ne
     * passe par aucune reprise de saisie et personne n'en est prevenu. La garder
     * rare, c'est la garder lisible.
     */
    public boolean canCorrect(Long groupId) {
        MonitorPrincipal principal = currentUser.principal().orElse(null);
        return principal != null && principal.isSysadmin() && canAccessGroup(groupId);
    }

    public void requireCorrect(Long groupId) {
        if (!canCorrect(groupId)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "Seul un administrateur systeme peut corriger un appel valide");
        }
    }

    public Monitor monitor() {
        return currentUser.requireMonitor();
    }
}
