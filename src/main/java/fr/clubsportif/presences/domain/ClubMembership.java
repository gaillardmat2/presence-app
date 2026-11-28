package fr.clubsportif.presences.domain;

import jakarta.persistence.*;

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

    /**
     * Groupe de rattachement dans ce club. C'est celui qui s'ouvre a la
     * connexion et qui sert de reference aux statistiques ; null tant qu'aucun
     * n'est assigne.
     *
     * <p>Ce n'est plus le seul groupe encadre : voir {@link #getExtraGroups()}.
     * La distinction est interne — a l'ecran, les groupes encadres se valent.
     * Elle existe parce qu'il faut bien ouvrir <em>une</em> feuille d'appel
     * quand on arrive sur l'application, et qu'un choix par defaut vaut mieux
     * qu'une liste a trancher chaque matin.</p>
     */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "group_id")
    private TrainingGroup group;

    /**
     * Les autres groupes encadres dans ce club.
     *
     * <h2>Pourquoi ils existent</h2>
     * Une ceinture noire tient le cours du dimanche et vient aussi encadrer un
     * soir de semaine. La regle « un moniteur, un groupe » le rendait
     * impossible : l'ajouter au second le retirait du premier, sans le dire.
     *
     * <p>Ajoutes plutot que substitues au groupe de rattachement : aucun
     * enregistrement existant ne change de sens, et les ecrans qui lisent
     * {@code getGroup()} continuent de repondre ce qu'ils repondaient. Ce qui
     * change, c'est la question posee par la feuille d'appel — « qui encadre ce
     * groupe » — a laquelle ces lignes-ci participent desormais.</p>
     */
    @ManyToMany(fetch = FetchType.LAZY)
    @JoinTable(name = "monitor_extra_group",
            joinColumns = @JoinColumn(name = "membership_id"),
            inverseJoinColumns = @JoinColumn(name = "group_id"))
    private java.util.Set<TrainingGroup> extraGroups = new java.util.LinkedHashSet<>();

    /**
     * Cette appartenance encadre-t-elle ce groupe, a quelque titre que ce soit ?
     *
     * <p>Rattachement ou groupe supplementaire : la feuille d'appel ne fait pas
     * la difference, et c'est voulu. Poser la question ici evite que chaque
     * appelant reinvente le « ou bien », et en oublie un.</p>
     */
    public boolean encadre(Long groupId) {
        if (groupId == null) {
            return false;
        }
        if (group != null && groupId.equals(group.getId())) {
            return true;
        }
        for (TrainingGroup autre : extraGroups) {
            if (groupId.equals(autre.getId())) {
                return true;
            }
        }
        return false;
    }

    /** Tous les groupes encadres dans ce club, rattachement compris. */
    public java.util.List<TrainingGroup> getGroupesEncadres() {
        java.util.List<TrainingGroup> tous = new java.util.ArrayList<>();
        if (group != null) {
            tous.add(group);
        }
        tous.addAll(extraGroups);
        return tous;
    }

    /**
     * Designation accordee par un administrateur : consulter les statistiques de
     * tous les groupes de ce club, sans droits d'administration pour autant.
     */
    @Column(name = "stats_all_groups", nullable = false)
    private boolean statsAllGroups = false;

    /**
     * Acces au module Cours, accorde club par club.
     *
     * <h2>Pourquoi un droit, et pas « tous les moniteurs »</h2>
     * Le contenu technique d'un club est sa matiere pedagogique : le gerant
     * decide qui la voit et qui l'ecrit. Un droit refusable par defaut est le
     * seul qui laisse ce choix — l'ouvrir a tous et compter sur la discretion
     * ne se retire plus ensuite.
     *
     * <p>Il vit sur l'appartenance, et non sur {@code Monitor}, pour la meme
     * raison que {@link #statsAllGroups} : quelqu'un qui encadre dans deux
     * clubs peut ecrire le programme de l'un sans toucher a celui de l'autre.
     * Un administrateur systeme n'a pas besoin de la case — voir
     * {@code MonitorPrincipal.getModules()}.</p>
     */
    @Column(name = "module_cours", nullable = false)
    private boolean moduleCours = false;

    // Une derogation permanente a vecu ici : une case « autorise a encadrer les
    // jours reserves ». Elle disait « cette personne encadre le mardi », alors
    // que la regle du club dit « elle encadre ce mardi-la ». Les laissez-passer
    // dates l'ont remplacee — voir WeekdayPass. Les colonnes restent en base,
    // inutilisees, pour que les sauvegardes prises entretemps se restaurent ;
    // elles partiront au nettoyage.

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


    /**
     * Responsable de l'un des groupes encadres dans ce club.
     *
     * <p>De <em>l'un</em>, et pas seulement du rattachement. La nuance s'est
     * vue le jour ou quelqu'un a repondu d'un groupe encadre « en plus » : le
     * badge « responsable » n'apparaissait pas sur son profil, et le journal du
     * compte n'annoncait jamais la nomination. La designation avait bien eu
     * lieu, mais rien ne le disait — ce qui est la pire forme d'un droit.</p>
     */
    public boolean isGroupResponsible() {
        if (monitor == null || monitor.getId() == null) {
            return false;
        }
        for (TrainingGroup encadre : getGroupesEncadres()) {
            if (encadre.getResponsibleMonitor() != null
                    && encadre.getResponsibleMonitor().getId() != null
                    && encadre.getResponsibleMonitor().getId().equals(monitor.getId())) {
                return true;
            }
        }
        return false;
    }

    public Long getClubId() {
        return club == null ? null : club.getId();
    }

    // ----------------------------------------------------------- accesseurs

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public Monitor getMonitor() {
        return monitor;
    }

    public void setMonitor(Monitor monitor) {
        this.monitor = monitor;
    }

    public Club getClub() {
        return club;
    }

    public void setClub(Club club) {
        this.club = club;
    }

    public Role getRole() {
        return role;
    }

    public void setRole(Role role) {
        this.role = role;
    }

    public TrainingGroup getGroup() {
        return group;
    }

    public void setGroup(TrainingGroup group) {
        this.group = group;
    }

    public java.util.Set<TrainingGroup> getExtraGroups() {
        return extraGroups;
    }

    public void setExtraGroups(java.util.Set<TrainingGroup> extraGroups) {
        this.extraGroups = extraGroups;
    }

    public boolean isStatsAllGroups() {
        return statsAllGroups;
    }

    public void setStatsAllGroups(boolean statsAllGroups) {
        this.statsAllGroups = statsAllGroups;
    }

    public boolean isModuleCours() {
        return moduleCours;
    }

    public void setModuleCours(boolean moduleCours) {
        this.moduleCours = moduleCours;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }

    public String getTrainingDays() {
        return trainingDays;
    }

    public void setTrainingDays(String trainingDays) {
        this.trainingDays = trainingDays;
    }
}
