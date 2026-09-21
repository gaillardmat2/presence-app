package fr.clubsportif.presences.security;

import fr.clubsportif.presences.domain.Club;
import fr.clubsportif.presences.domain.Monitor;
import fr.clubsportif.presences.domain.Student;
import fr.clubsportif.presences.domain.TrainingGroup;
import fr.clubsportif.presences.domain.WeekdayPass;
import fr.clubsportif.presences.repository.StudentRepository;
import fr.clubsportif.presences.repository.TrainingGroupRepository;
import fr.clubsportif.presences.repository.WeekdayPassRepository;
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
    private final WeekdayPassRepository passRepository;

    public AccessGuard(CurrentUser currentUser,
                       TrainingGroupRepository groupRepository,
                       StudentRepository studentRepository,
                       WeekdayPassRepository passRepository) {
        this.currentUser = currentUser;
        this.groupRepository = groupRepository;
        this.studentRepository = studentRepository;
        this.passRepository = passRepository;
    }

    /**
     * Ouvrir la seance d'un groupe a une date.
     *
     * <p>C'est l'acces au groupe, plus une condition qui ne vaut que sur les
     * jours ou le club exige la ceinture noire : on ouvre la seance de ce
     * jour-la si l'on a un laissez-passer <strong>pour cette date</strong>. Une
     * autorisation permanente ne pouvait pas dire cela — et c'est justement la
     * moitie de la regle qui porte sur la consultation : passe la seance
     * encadree, les autres mardis restent fermes.</p>
     *
     * <p>Un grade inconnu laisse passer. Bloquer sur une information manquante
     * aurait ferme la feuille d'appel a tout le monde le jour de la mise en
     * ligne, ceintures noires comprises.</p>
     */
    public boolean canOpenSession(TrainingGroup group, java.time.LocalDate date) {
        if (group == null || date == null || !canAccessGroup(group.getId())) {
            return false;
        }
        Club club = group.getClub();
        if (club == null || !club.requiresBlackBelt(date.getDayOfWeek())) {
            return true;
        }
        MonitorPrincipal principal = currentUser.principal().orElse(null);
        if (principal == null) {
            return false;
        }
        if (principal.isAdminIn(club.getId())) {
            return true;
        }
        Monitor moniteur = currentUser.monitor().orElse(null);
        if (moniteur == null) {
            return false;
        }
        if (!moniteur.hasBelt() || moniteur.isBlackBelt()) {
            return true;
        }
        return passRepository.findByMonitorAndGroupAndSessionDate(moniteur, group, date)
                .map(WeekdayPass::isGranted)
                .orElse(false);
    }

    public void requireSessionAccess(TrainingGroup group, java.time.LocalDate date) {
        if (!canOpenSession(group, date)) {
            throw new SessionNotAllowedException(group, date);
        }
    }

    /**
     * Refus d'ouvrir une seance faute de laissez-passer. Une exception a part,
     * et non une 403 : l'ecran qui la traite propose de demander l'autorisation,
     * ce qu'une page d'erreur generique ne pourrait pas faire.
     */
    public static class SessionNotAllowedException extends RuntimeException {

        private final transient TrainingGroup group;
        private final java.time.LocalDate date;

        public SessionNotAllowedException(TrainingGroup group, java.time.LocalDate date) {
            super("Seance non autorisee");
            this.group = group;
            this.date = date;
        }

        public TrainingGroup getGroup() {
            return group;
        }

        public java.time.LocalDate getDate() {
            return date;
        }
    }

    /**
     * Acces en lecture et en pointage sur un groupe.
     *
     * <p>La question posee est « qu'est-ce que cette personne peut faire
     * <em>dans le club de ce groupe</em> ». Elle etait posee autrement — « ce
     * groupe est-il dans mon club en cours » — et cela avait une consequence
     * qu'on a decouverte a l'usage : qui encadre dans deux clubs ne pouvait
     * inscrire un eleve que dans celui qui etait selectionne, l'autre repondant
     * 403 sans rien expliquer. Le club en cours decide de ce qu'on <em>voit</em>
     * a l'ouverture d'un ecran ; il ne decide plus de ce qu'on a le droit de
     * faire.</p>
     */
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
        Long clubId = clubIdOf(groupId);
        if (clubId == null) {
            return false;
        }
        MonitorPrincipal.ClubAccess acces = principal.accessIn(clubId);
        if (acces == null) {
            return false;
        }
        // « Encadre-t-elle ce groupe », et non « est-ce son rattachement » : un
        // moniteur ajoute au groupe du mardi apparaissait sur la feuille sans
        // pouvoir l'ouvrir, ce qui est la pire des deux reponses.
        return acces.isAdmin() || acces.encadre(groupId);
    }

    /** Le club d'un groupe, ou null si le groupe n'existe pas. */
    private Long clubIdOf(Long groupId) {
        TrainingGroup group = groupId == null ? null : groupRepository.findById(groupId).orElse(null);
        Club club = group == null ? null : group.getClub();
        return club == null ? null : club.getId();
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

    /**
     * Un administrateur de club ne sort pas de <em>ses</em> clubs, un sysadmin
     * oui. Le pluriel est le correctif : la meme personne peut administrer deux
     * clubs, et le club affiche a l'ecran n'a pas a lui retirer l'autre.
     */
    public boolean canAccessClub(Long clubId) {
        MonitorPrincipal principal = currentUser.principal().orElse(null);
        if (principal == null || clubId == null) {
            return false;
        }
        return principal.isAdminIn(clubId);
    }

    public void requireClubAccess(Long clubId) {
        if (!canAccessClub(clubId)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Ce club ne vous est pas accessible");
        }
    }

    /**
     * Administrateur systeme ? La question, sans la sanction.
     *
     * <p>{@link #requireSysadmin()} refuse ; celle-ci repond. Un ecran qui doit
     * <em>montrer</em> un bloc au sysadmin et le taire aux autres a besoin de
     * demander, pas d'etre interrompu — appeler la version qui leve rendrait la
     * page entiere inaccessible a un administrateur de club qui a pourtant le
     * droit d'y etre.</p>
     */
    public boolean isSysadmin() {
        MonitorPrincipal principal = currentUser.principal().orElse(null);
        return principal != null && principal.isSysadmin();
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
        return principal != null && principal.isResponsibleForGroup(groupId);
    }

    /**
     * Renseigner ou corriger le grade d'un eleve.
     *
     * <p>Regle plus large que celle des fiches, et c'est voulu : <strong>tout
     * moniteur du groupe</strong> peut le faire. C'est lui qui voit l'eleve
     * chaque semaine et qui assiste au passage ; l'obliger a demander a un
     * administrateur pour inscrire une ceinture aurait garanti des fiches
     * incompletes. La tenue des coordonnees reste, elle, reservee au
     * responsable et aux administrateurs — ce sont deux decisions distinctes,
     * et elles portent donc deux noms.</p>
     */
    public boolean canEditBelt(Long groupId) {
        return canAccessGroup(groupId);
    }

    public void requireEditBelt(Long groupId) {
        if (!canEditBelt(groupId)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "Seuls les moniteurs de ce groupe peuvent modifier un grade");
        }
    }

    /**
     * Retoucher la fiche d'un eleve depuis les ecrans moniteur.
     *
     * <p>Le moniteur responsable du groupe, et l'administrateur du club — qui
     * peut deja le faire depuis l'administration. Leur refuser le bouton ici
     * n'ajoutait aucune securite : cela obligeait seulement a ressortir de
     * l'ecran ou l'on avait l'eleve sous les yeux pour aller chercher la meme
     * fiche ailleurs.</p>
     */
    public boolean canEditStudentRecord(Long groupId) {
        if (groupId == null) {
            return false;
        }
        return isResponsibleFor(groupId) || canAccessClub(clubIdOf(groupId));
    }

    public void requireEditStudentRecord(Long groupId) {
        if (!canEditStudentRecord(groupId)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "Seuls le moniteur responsable du groupe ou un administrateur du club "
                            + "peuvent modifier une fiche eleve");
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
        if (principal != null && targetGroupId != null) {
            // Responsable d'un groupe : il peut transferer vers un autre groupe
            // du meme club — celui du groupe d'accueil, et non celui qui se
            // trouve affiche a l'ecran.
            //
            // Responsable de n'importe lequel de ses groupes dans ce club, et
            // pas seulement de son rattachement. La nuance n'etait pas
            // theorique : depuis qu'on peut repondre d'un groupe encadre « en
            // plus », l'ecran montrait le bouton « Modifier la fiche » —
            // canEditStudentRecord lit bien tous les groupes — et
            // l'enregistrement repondait 403. Un droit reconnu d'un cote et
            // refuse de l'autre est pire qu'un droit refuse des le depart.
            Long clubId = clubIdOf(targetGroupId);
            MonitorPrincipal.ClubAccess acces = principal.accessIn(clubId);
            if (acces != null && !acces.responsibleGroupIds().isEmpty()) {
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

    // ------------------------------------------------------------- les cours

    /**
     * Ouvrir le module Cours dans ce club.
     *
     * <p>Le module n'a pas de regle d'URL dans {@code SecurityConfig}, comme les
     * sondages et pour la meme raison : le club demande vient d'un parametre,
     * pas du chemin, et une regle d'URL ne saurait pas lequel. Le tri se fait
     * donc ici, a chaque entree de controleur.</p>
     */
    public boolean canUseCours(Long clubId) {
        MonitorPrincipal principal = currentUser.principal().orElse(null);
        return principal != null && principal.accedeAuxCoursDe(clubId);
    }

    public void requireCours(Long clubId) {
        if (!canUseCours(clubId)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "Le module Cours ne vous a pas ete ouvert pour ce club");
        }
    }

    /** Ecrire le catalogue et lancer une generation : reserve au gerant du club. */
    public boolean canEditCours(Long clubId) {
        MonitorPrincipal principal = currentUser.principal().orElse(null);
        return principal != null && principal.redigeLesCoursDe(clubId);
    }

    public void requireEditCours(Long clubId) {
        if (!canEditCours(clubId)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "Seul un gerant de ce club modifie le programme technique");
        }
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
        if (principal.encadre(groupId)) {
            return;
        }
        if (principal.canSeeAllStatisticsIn(clubIdOf(groupId))) {
            return;
        }
        throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                "Les statistiques de ce groupe ne vous sont pas accessibles");
    }

    /**
     * Hors interface d'administration, meme un administrateur est limite a son
     * propre groupe : c'est la regle 7 du cahier des charges.
     */
    public boolean encadre(Long groupId) {
        MonitorPrincipal principal = currentUser.principal().orElse(null);
        return principal != null && groupId != null && principal.encadre(groupId);
    }

    public void requireOwnGroup(Long groupId) {
        MonitorPrincipal principal = currentUser.principal().orElse(null);
        if (principal == null || !principal.encadre(groupId)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "Hors de l'administration, vous n'agissez que sur vos propres groupes");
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
        return principal.isAdminIn(clubIdOf(groupId)) || isResponsibleFor(groupId);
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
        return principal.isAdminIn(clubIdOf(groupId)) || isResponsibleFor(groupId);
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
