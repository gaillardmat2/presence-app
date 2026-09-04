package fr.clubsportif.presences.security;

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
    /** Version de la photo de profil : sert de parametre d'URL, null si aucune photo. */
    private final Long photoVersion;

    /**
     * Clubs auxquels le moniteur appartient, pour le selecteur de la barre du
     * haut. Le club en cours est {@link #clubId} ; les autres sont a un clic.
     */
    private final List<ClubOption> clubs;

    /** Une entree du selecteur de club. */
    public record ClubOption(Long id, String name) {

        public Long getId() {
            return id;
        }

        public String getName() {
            return name;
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
        this.photoVersion = monitor.getPhotoUpdatedAt() == null
                ? null
                : monitor.getPhotoUpdatedAt().toEpochMilli();

        List<ClubOption> options = new ArrayList<>();
        for (ClubMembership membership : monitor.getMemberships()) {
            if (membership.getClub() != null) {
                options.add(new ClubOption(membership.getClub().getId(), membership.getClub().getName()));
            }
        }
        options.sort(Comparator.comparing(ClubOption::name, Comparator.nullsLast(String::compareToIgnoreCase)));
        this.clubs = List.copyOf(options);
    }

    @Override
    public Collection<? extends GrantedAuthority> getAuthorities() {
        List<GrantedAuthority> authorities = new ArrayList<>();
        authorities.add(new SimpleGrantedAuthority(role.authority()));
        // Un sysadmin dispose aussi des droits d'administration de club.
        if (role == Role.SYSADMIN) {
            authorities.add(new SimpleGrantedAuthority(Role.CLUB_ADMIN.authority()));
        }
        if (role != Role.MONITOR) {
            authorities.add(new SimpleGrantedAuthority(Role.MONITOR.authority()));
        }
        return authorities;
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

    /** Statistiques de tous les groupes : par le role, ou par designation. */
    public boolean canSeeAllStatistics() {
        return isAdmin() || statsAllGroups;
    }

    public boolean isAdmin() {
        return role != null && role.isAdmin();
    }

    public boolean isSysadmin() {
        return role == Role.SYSADMIN;
    }

    public List<ClubOption> getClubs() {
        return clubs;
    }

    /** Le selecteur de club n'a de sens qu'a partir de deux clubs. */
    public boolean isMultiClub() {
        return clubs.size() > 1;
    }
}
