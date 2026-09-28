package fr.clubsportif.presences.security;

import fr.clubsportif.presences.domain.AppModule;
import fr.clubsportif.presences.domain.ClubMembership;
import fr.clubsportif.presences.domain.Monitor;
import fr.clubsportif.presences.domain.Role;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;

/**
 * Utilisateur connecte. On ne garde que l'essentiel en session : l'entite
 * Monitor est rechargee par les services quand ils en ont besoin.
 */
public class MonitorPrincipal implements UserDetails {

    private final Long id;
    private final String email;
    private final String passwordHash;
    private final String fullName;
    private final String initials;
    private final Role role;
    private final Long clubId;
    private final String clubName;
    private final Long groupId;
    private final String groupName;
    private final boolean groupResponsible;
    private final boolean enabled;
    private final boolean statsAllGroups;
    /** Siege au conseil d'administration : ouvre le depot du CA, rien d'autre. */
    private final boolean boardMember;
    /** Version de la photo de profil : sert de parametre d'URL, null si aucune photo. */
    private final Long photoVersion;

    /** Module ouvert la derniere fois. Null tant que rien n'a ete choisi. */
    private final AppModule activeModule;

    /**
     * Ce que le moniteur peut faire, <strong>club par club</strong>.
     *
     * <p>Ce n'est pas seulement la liste du selecteur : c'est la source des
     * droits. Les champs {@link #clubId}, {@link #groupId} et {@link #role}
     * ci-dessus decrivent le club <em>en cours</em>, et servent a l'affichage.
     * Les faire servir aussi aux droits avait une consequence qu'on a decouverte
     * a l'usage : quelqu'un qui encadre dans deux clubs ne pouvait rien faire
     * dans l'autre — inscrire un eleve dans le second club echouait en 403 tant
     * que le selecteur n'avait pas bascule. Les droits se lisent donc ici, dans
     * l'appartenance au club concerne.</p>
     */
    private final List<ClubAccess> clubs;

    /**
     * Une appartenance, telle que la session la retient : le club, et ce que la
     * personne y peut. Les accesseurs {@code getId()} et {@code getName()}
     * existent pour le selecteur de la barre du haut.
     */
    public record ClubAccess(Long id, String name, Role role, Long groupId,
                             boolean groupResponsible, boolean statsAllGroups,
                             boolean moduleCours,
                             List<Long> groupIds, List<Long> responsibleGroupIds) {

        public Long getId() {
            return id;
        }

        public String getName() {
            return name;
        }

        public boolean isAdmin() {
            return role != null && role.isAdmin();
        }

        /**
         * Ce groupe fait-il partie de ceux encadres dans ce club ?
         *
         * <p>{@code groupId} n'est que le rattachement — celui qui s'ouvre a la
         * connexion. Depuis qu'un moniteur peut encadrer plusieurs groupes, s'y
         * fier revenait a refuser l'acces aux autres : la personne apparaissait
         * sur la feuille du mardi sans pouvoir l'ouvrir.</p>
         */
        public boolean encadre(Long id) {
            return id != null && groupIds.contains(id);
        }

        /** Responsable de ce groupe-la, et pas seulement de son rattachement. */
        public boolean estResponsableDe(Long id) {
            return id != null && responsibleGroupIds.contains(id);
        }
    }

    public MonitorPrincipal(Monitor monitor) {
        this.id = monitor.getId();
        this.email = monitor.getEmail();
        this.passwordHash = monitor.getPasswordHash();
        this.fullName = monitor.getFullName();
        this.initials = monitor.getInitials();
        this.role = monitor.getRole();
        this.clubId = monitor.getClub() == null ? null : monitor.getClub().getId();
        this.clubName = monitor.getClub() == null ? null : monitor.getClub().getName();
        this.groupId = monitor.getGroup() == null ? null : monitor.getGroup().getId();
        this.groupName = monitor.getGroup() == null ? null : monitor.getGroup().getName();
        this.groupResponsible = monitor.isGroupResponsible();
        this.enabled = monitor.isEnabled() && monitor.isRegistered();
        this.statsAllGroups = monitor.isStatsAllGroups();
        this.boardMember = monitor.isBoardMember();
        this.photoVersion = monitor.getPhotoUpdatedAt() == null
                ? null
                : monitor.getPhotoUpdatedAt().toEpochMilli();
        this.activeModule = monitor.getActiveModule();

        List<ClubAccess> acces = new ArrayList<>();
        for (ClubMembership membership : monitor.getMemberships()) {
            if (membership.getClub() != null) {
                // Tous les groupes encadres dans ce club, et ceux dont la
                // personne repond. Retenus a la connexion, comme le reste du
                // principal : ce sont eux que consultera AccessGuard a chaque
                // requete, sans retoucher la base.
                List<Long> groupes = new ArrayList<>();
                List<Long> responsable = new ArrayList<>();
                for (var groupe : membership.getGroupesEncadres()) {
                    if (groupe.getId() == null) {
                        continue;
                    }
                    groupes.add(groupe.getId());
                    if (groupe.getResponsibleMonitor() != null
                            && groupe.getResponsibleMonitor().getId() != null
                            && groupe.getResponsibleMonitor().getId().equals(monitor.getId())) {
                        responsable.add(groupe.getId());
                    }
                }
                // Trie avant de figer. Les groupes viennent d'un Set Hibernate,
                // dont l'ordre d'iteration n'est pas garanti d'une requete a
                // l'autre ; AccountChangeFilter compare ces listes membre a
                // membre pour decider si la session est perimee. Non triees,
                // elles differaient d'elles-memes et le principal etait reecrit
                // en session a chaque requete — le meme contenu, sans cesse
                // declare change.
                groupes.sort(Comparator.naturalOrder());
                responsable.sort(Comparator.naturalOrder());
                acces.add(new ClubAccess(
                        membership.getClub().getId(),
                        membership.getClub().getName(),
                        membership.getRole(),
                        membership.getGroup() == null ? null : membership.getGroup().getId(),
                        membership.isGroupResponsible(),
                        membership.isStatsAllGroups(),
                        membership.isModuleCours(),
                        List.copyOf(groupes),
                        List.copyOf(responsable)));
            }
        }
        acces.sort(Comparator.comparing(ClubAccess::name, Comparator.nullsLast(String::compareToIgnoreCase)));
        this.clubs = List.copyOf(acces);
    }

    /**
     * Les autorites decrivent ce que la personne peut <em>atteindre</em>, pas ce
     * qu'elle peut faire : administratrice dans un seul de ses clubs, elle doit
     * pouvoir ouvrir l'administration sans avoir a deviner qu'il faut d'abord
     * basculer de club. C'est {@code AccessGuard} qui tranche ensuite, club par
     * club. Les faire dependre du club en cours revenait a retirer le menu a
     * quelqu'un qui y avait droit ailleurs.
     */
    @Override
    public Collection<? extends GrantedAuthority> getAuthorities() {
        Role plusHaut = highestRole();
        List<GrantedAuthority> authorities = new ArrayList<>();
        authorities.add(new SimpleGrantedAuthority(plusHaut.authority()));
        if (plusHaut == Role.SYSADMIN) {
            authorities.add(new SimpleGrantedAuthority(Role.CLUB_ADMIN.authority()));
        }
        if (plusHaut != Role.MONITOR) {
            authorities.add(new SimpleGrantedAuthority(Role.MONITOR.authority()));
        }
        // Le conseil d'administration n'est pas un echelon de la hierarchie
        // — on n'est pas « plus » qu'un gerant parce qu'on y siege — mais une
        // autorite a part, qui n'ouvre que le depot.
        if (boardMember || plusHaut == Role.SYSADMIN) {
            authorities.add(new SimpleGrantedAuthority("ROLE_BOARD"));
        }
        return authorities;
    }

    /** Le role le plus etendu, tous clubs confondus. */
    private Role highestRole() {
        if (role == Role.SYSADMIN) {
            return Role.SYSADMIN;
        }
        Role plusHaut = role == null ? Role.MONITOR : role;
        for (ClubAccess acces : clubs) {
            if (acces.isAdmin() && !plusHaut.isAdmin()) {
                plusHaut = acces.role();
            }
        }
        return plusHaut;
    }

    // ------------------------------------------------- droits, club par club

    /** L'appartenance a ce club, ou null si la personne n'y est pas. */
    public ClubAccess accessIn(Long clubId) {
        if (clubId == null) {
            return null;
        }
        for (ClubAccess acces : clubs) {
            if (clubId.equals(acces.id())) {
                return acces;
            }
        }
        return null;
    }

    public boolean belongsTo(Long clubId) {
        return accessIn(clubId) != null;
    }

    /** Administrateur <em>de ce club</em> — le sysadmin l'est partout. */
    public boolean isAdminIn(Long clubId) {
        if (isSysadmin()) {
            return true;
        }
        ClubAccess acces = accessIn(clubId);
        return acces != null && acces.isAdmin();
    }

    /** Administrateur quelque part : sert a proposer le menu, pas a autoriser. */
    public boolean isAdminSomewhere() {
        if (isSysadmin()) {
            return true;
        }
        for (ClubAccess acces : clubs) {
            if (acces.isAdmin()) {
                return true;
            }
        }
        return false;
    }

    /** Ce groupe est-il l'un de ceux que la personne encadre, tous clubs confondus ? */
    public boolean encadre(Long groupId) {
        if (groupId == null) {
            return false;
        }
        for (ClubAccess acces : clubs) {
            if (acces.encadre(groupId)) {
                return true;
            }
        }
        return false;
    }

    /** Responsable de ce groupe precis, dans le club ou il se trouve. */
    public boolean isResponsibleForGroup(Long groupId) {
        if (groupId == null) {
            return false;
        }
        for (ClubAccess acces : clubs) {
            if (acces.estResponsableDe(groupId)) {
                return true;
            }
        }
        return false;
    }

    /** Statistiques de tous les groupes de ce club : par le role, ou par designation. */
    public boolean canSeeAllStatisticsIn(Long clubId) {
        if (isSysadmin()) {
            return true;
        }
        ClubAccess acces = accessIn(clubId);
        return acces != null && (acces.isAdmin() || acces.statsAllGroups());
    }

    /** Les clubs que la personne administre. Vide pour un moniteur ordinaire. */
    public List<ClubAccess> administeredClubs() {
        List<ClubAccess> administres = new ArrayList<>();
        for (ClubAccess acces : clubs) {
            if (isSysadmin() || acces.isAdmin()) {
                administres.add(acces);
            }
        }
        return administres;
    }

    @Override
    public String getPassword() {
        return passwordHash;
    }

    @Override
    public String getUsername() {
        return email;
    }

    @Override
    public boolean isAccountNonExpired() {
        return true;
    }

    @Override
    public boolean isAccountNonLocked() {
        return true;
    }

    @Override
    public boolean isCredentialsNonExpired() {
        return true;
    }

    @Override
    public boolean isEnabled() {
        return enabled;
    }

    public Long getId() {
        return id;
    }

    public String getEmail() {
        return email;
    }

    public String getFullName() {
        return fullName;
    }

    public String getInitials() {
        return initials;
    }

    public Role getRole() {
        return role;
    }

    public Long getClubId() {
        return clubId;
    }

    public String getClubName() {
        return clubName;
    }

    public Long getGroupId() {
        return groupId;
    }

    public String getGroupName() {
        return groupName;
    }

    public boolean isGroupResponsible() {
        return groupResponsible;
    }

    public Long getPhotoVersion() {
        return photoVersion;
    }

    public boolean isHasPhoto() {
        return photoVersion != null;
    }

    public boolean isStatsAllGroups() {
        return statsAllGroups;
    }

    public boolean isBoardMember() {
        return boardMember;
    }

    /**
     * Statistiques de tous les groupes, dans au moins un club. Sert a proposer
     * l'ecran ; la portee reelle se decide club par club, plus haut.
     */
    public boolean canSeeAllStatistics() {
        if (isAdminSomewhere() || statsAllGroups) {
            return true;
        }
        for (ClubAccess acces : clubs) {
            if (acces.statsAllGroups()) {
                return true;
            }
        }
        return false;
    }

    // ------------------------------------------------------------- les modules

    /**
     * Les modules que cette personne peut ouvrir.
     *
     * <p>Les presences sont a tout le monde : c'est le metier de l'application.
     * La comptabilite ne s'ouvre qu'a qui gere un club — un moniteur qui prend
     * l'appel n'a rien a y voir, et la lui montrer grisee ne ferait que poser
     * une question a laquelle personne ne repondrait.</p>
     */
    public List<AppModule> getModules() {
        List<AppModule> ouverts = new ArrayList<>();
        ouverts.add(AppModule.PRESENCES);
        if (isAdminSomewhere()) {
            ouverts.add(AppModule.COMPTABILITE);
        }
        // Les sondages sont a tout le monde : un moniteur ecrit et depouille
        // les SIENS, ce qui ne regarde personne d'autre. La restriction utile
        // n'est pas a l'entree du module mais sur ce qu'on y voit — voir
        // SurveyService.
        ouverts.add(AppModule.SONDAGES);
        // Les cours ne s'ouvrent que sur decision : c'est la matiere pedagogique
        // du club, et le gerant choisit qui la voit. Un administrateur systeme
        // ou un gerant l'a d'office — exiger qu'il se donne la case a lui-meme
        // aurait produit un module que personne ne peut ouvrir le jour ou il
        // faut y donner acces.
        if (isAdminSomewhere() || accedeAuxCours()) {
            ouverts.add(AppModule.COURS);
        }
        return ouverts;
    }

    /** Le droit « module Cours » dans l'un quelconque de ses clubs. */
    public boolean accedeAuxCours() {
        if (isSysadmin()) {
            return true;
        }
        for (ClubAccess acces : clubs) {
            if (acces.moduleCours() || acces.isAdmin()) {
                return true;
            }
        }
        return false;
    }

    /** Le droit « module Cours » dans ce club-la, et pas dans un autre. */
    public boolean accedeAuxCoursDe(Long clubId) {
        if (isSysadmin()) {
            return true;
        }
        ClubAccess acces = accessIn(clubId);
        return acces != null && (acces.moduleCours() || acces.isAdmin());
    }

    /**
     * Ecrire le programme, et non seulement le lire.
     *
     * <p>Un moniteur a qui l'on a ouvert les cours consulte la seance du jour et
     * ecrit son retour apres le cours — c'est tout l'interet. Mais le catalogue
     * des techniques engage le club entier : il reste au gerant. Deux droits,
     * donc, et non un seul avec un commentaire.</p>
     */
    public boolean redigeLesCoursDe(Long clubId) {
        return isAdminIn(clubId);
    }

    /**
     * Cette personne voit-elle plus d'un module ?
     *
     * <p>C'est la question que pose la barre de contexte, et elle se pose ainsi
     * plutot qu'en nommant la comptabilite : un troisieme module est arrive, un
     * quatrieme arrivera, et une condition qui les enumere finit toujours par en
     * oublier un.</p>
     */
    public boolean isPlusieursModules() {
        return getModules().size() > 1;
    }

    public boolean canUse(AppModule module) {
        return module != null && getModules().contains(module);
    }

    /**
     * Le module retenu, s'il est encore ouvert a la personne. Un gerant retrograde
     * en simple moniteur garde {@code COMPTABILITE} en base ; ce filtre evite de
     * le renvoyer vers un module qu'il ne peut plus atteindre.
     */
    public AppModule getActiveModule() {
        return canUse(activeModule) ? activeModule : null;
    }

    /** Administrateur dans le club en cours. Pour les droits, voir {@link #isAdminIn}. */
    public boolean isAdmin() {
        return role != null && role.isAdmin();
    }

    public boolean isSysadmin() {
        return role == Role.SYSADMIN;
    }

    public List<ClubAccess> getClubs() {
        return clubs;
    }

    /** Le selecteur de club n'a de sens qu'a partir de deux clubs. */
    public boolean isMultiClub() {
        return clubs.size() > 1;
    }
}
