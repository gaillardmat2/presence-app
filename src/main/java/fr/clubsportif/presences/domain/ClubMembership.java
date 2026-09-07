package fr.clubsportif.presences.domain;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.time.Instant;

/**
 * L'appartenance d'un moniteur a un club.
 *
 * Une personne peut encadrer dans plusieurs clubs de l'organisation, avec un
 * role different dans chacun. En revanche, <strong>au sein d'un meme club elle
 * n'appartient qu'a un seul groupe</strong> : c'est la contrainte d'unicite
 * (moniteur, club) qui la porte, et non plus une colonne sur le moniteur.
 *
 * Ce qui est propre a la personne — nom, e-mail, mot de passe, photo — reste sur
 * {@link Monitor}. Ce qui depend du club vit ici : le role, le groupe, et l'acces
 * aux statistiques de tous les groupes.
 *
 * Le role d'administrateur systeme fait exception : il porte sur tout le systeme,
 * pas sur un club, et se trouve donc sur {@link Monitor#isSysadmin()}.
 */
@Entity
@Table(name = "club_membership",
        uniqueConstraints = @UniqueConstraint(
                name = "uk_membership_monitor_club",
                columnNames = {"monitor_id", "club_id"}))
@Getter
@Setter
public class ClubMembership {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "monitor_id", nullable = false)
    private Monitor monitor;

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "club_id", nullable = false)
    private Club club;

    /**
     * Role dans ce club. Seuls {@code MONITOR} et {@code CLUB_ADMIN} ont un sens
     * ici : {@code SYSADMIN} n'est pas rattache a un club.
     */
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Role role = Role.MONITOR;

    /** Groupe encadre dans ce club. Au plus un ; null tant qu'aucun n'est assigne. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "group_id")
    private TrainingGroup group;

    /**
     * Designation accordee par un administrateur : consulter les statistiques de
     * tous les groupes de ce club, sans droits d'administration pour autant.
     */
    @Column(name = "stats_all_groups", nullable = false)
    private boolean statsAllGroups = false;

    /**
     * Derogation : cette personne encadre les jours reserves aux ceintures
     * noires sans en etre une.
     *
     * <p>Elle vit sur le rattachement, et non sur le compte : une exception
     * accordee dans un club ne vaut pas dans un autre. Le motif, la date et
     * l'auteur sont conserves parce qu'une derogation sans trace est
     * indistinguable d'une case cochee par distraction — et c'est justement ce
     * qu'elle doit prouver.</p>
     */
    @Column(name = "weekday_exception", nullable = false)
    private boolean weekdayException = false;

    @Column(name = "weekday_exception_reason", length = 300)
    private String weekdayExceptionReason;

    @Column(name = "weekday_exception_at")
    private Instant weekdayExceptionAt;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "weekday_exception_by_id")
    private Monitor weekdayExceptionBy;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    /**
     * Jours d'entrainement, en clair : « SUNDAY,SATURDAY ». Voir
     * {@link fr.clubsportif.presences.domain.TrainingDays} pour le format et la
     * regle qui s'y attache.
     */
    @Column(name = "training_days", nullable = false, length = 60)
    private String trainingDays = TrainingDays.DEFAULT;

    public java.util.Set<java.time.DayOfWeek> getDays() {
        return TrainingDays.parse(trainingDays);
    }

    public void setDays(java.util.Set<java.time.DayOfWeek> jours) {
        this.trainingDays = TrainingDays.format(jours);
    }

    /** « dimanche », « mardi et samedi ». */
    public String getDaysLabel() {
        return TrainingDays.label(getDays());
    }

    public boolean trainsOn(java.time.DayOfWeek jour) {
        return getDays().contains(jour);
    }


    /** Responsable du groupe encadre dans ce club. */
    public boolean isGroupResponsible() {
        return group != null
                && group.getResponsibleMonitor() != null
                && group.getResponsibleMonitor().getId() != null
                && monitor != null
                && group.getResponsibleMonitor().getId().equals(monitor.getId());
    }

    public Long getClubId() {
        return club == null ? null : club.getId();
    }
}
