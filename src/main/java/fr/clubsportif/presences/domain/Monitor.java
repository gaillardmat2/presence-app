package fr.clubsportif.presences.domain;

import jakarta.persistence.*;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;

/**
 * Un moniteur. C'est le seul type de compte pouvant se connecter.
 *
 * Cette entite ne porte plus que la <strong>personne</strong> : identite,
 * identifiants, photo. Son rattachement au monde du club — club, role, groupe —
 * vit dans {@link ClubMembership}, une ligne par club, car une meme personne
 * peut encadrer dans plusieurs clubs avec un role different dans chacun. Au sein
 * d'un club, elle n'a qu'un seul groupe : c'est l'unicite (moniteur, club) qui
 * l'impose.
 *
 * Une seule appartenance est <em>active</em> a la fois : celle du club
 * selectionne, retenue dans {@link #activeClubId}. Les accesseurs derives
 * ci-dessous ({@code getClub()}, {@code getGroup()}, {@code getRole()}) parlent
 * toujours de cette appartenance-la — ce que le moniteur voit a l'ecran a un
 * instant donne.
 */
@Entity
@Table(name = "monitor", uniqueConstraints = @UniqueConstraint(name = "uk_monitor_email", columnNames = "email"))
public class Monitor {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /**
     * Appartenances aux clubs. Chargee paresseusement : l'entite est rechargee a
     * chaque requete par le filtre de securite, et la collection ne compte que
     * quelques lignes.
     */
    @OneToMany(mappedBy = "monitor", cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.LAZY)
    private List<ClubMembership> memberships = new ArrayList<>();

    /**
     * Club selectionne. Retenu en base plutot qu'en session pour que le filtre de
     * securite, qui recharge le compte par identifiant sans acces a la session,
     * reconstruise le meme contexte. Null, ou pointant vers un club quitte
     * depuis : la premiere appartenance sert alors de repli.
     */
    @Column(name = "active_club_id")
    private Long activeClubId;

    /**
     * Module ouvert : presences ou comptabilite. Retenu sur le compte pour la
     * meme raison que le club — le filtre de securite recharge le moniteur sans
     * acces a la session, et doit reconstruire le meme contexte.
     *
     * <p>Stocke en texte plutot qu'en enumeration mappee : une sauvegarde plus
     * ancienne, ou une valeur devenue obsolete apres renommage, ne doit pas
     * empecher le compte de se charger. {@link #getActiveModule()} rend null
     * dans ce cas, et l'ecran de choix reprend la main.</p>
     */
    @Column(name = "active_module", length = 20)
    private String activeModule;

    /** Le module retenu, ou null : rien n'a encore ete choisi. */
    public AppModule getActiveModule() {
        return AppModule.parse(activeModule);
    }

    public void setActiveModule(AppModule module) {
        this.activeModule = module == null ? null : module.name();
    }

    /**
     * Administrateur systeme. Porte sur tout le systeme et non sur un club :
     * c'est pourquoi ce role est ici et non dans {@link ClubMembership}. Leur
     * nombre est plafonne (voir {@code MonitorService.SYSADMIN_LIMIT}).
     */
    @Column(nullable = false)
    private boolean sysadmin = false;

    /**
     * Membre du conseil d'administration de l'ASBL.
     *
     * <p>Independant des autres roles, et volontairement : le tresorier n'encadre
     * pas forcement un groupe, et celui qui tient les sauvegardes ne siege pas
     * forcement au conseil. Ce drapeau n'ouvre qu'une chose, le depot du CA.</p>
     */
    @Column(name = "board_member", nullable = false)
    private boolean boardMember = false;

    /**
     * La personne derriere le compte. L'identite vit la : une personne peut
     * etre monitrice ici et eleve ailleurs, et n'a pas a exister deux fois.
     *
     * <p>Nullable, et ce n'est pas un oubli. Une sauvegarde prise avant que
     * cette table n'existe se restaure sans personne rattachee ; les accesseurs
     * ci-dessous retombent alors sur les colonnes de la fiche, et rien ne
     * casse.</p>
     */
    @ManyToOne(fetch = FetchType.EAGER)
    @JoinColumn(name = "person_id")
    private Person person;

    /**
     * Prenom et nom sont <strong>ecrits aux deux endroits</strong> : ils font
     * autorite sur la personne, et restent recopies ici parce que plusieurs
     * requetes trient encore sur ces colonnes. Une valeur figee de ce cote
     * ferait apparaitre un moniteur renomme au mauvais endroit d'une liste, et
     * personne ne verrait pourquoi. La duplication disparaitra avec les tris,
     * pas avant.
     */
    @NotBlank(message = "Le prenom est obligatoire")
    @Column(name = "first_name", nullable = false, length = 80)
    private String firstName;

    @NotBlank(message = "Le nom est obligatoire")
    @Column(name = "last_name", nullable = false, length = 80)
    private String lastName;

    public String getFirstName() {
        return person != null ? person.getFirstName() : firstName;
    }

    public void setFirstName(String valeur) {
        this.firstName = valeur;
        if (person != null) {
            person.setFirstName(valeur);
        }
    }

    public String getLastName() {
        return person != null ? person.getLastName() : lastName;
    }

    public void setLastName(String valeur) {
        this.lastName = valeur;
        if (person != null) {
            person.setLastName(valeur);
        }
    }

    public String getPhone() {
        return person != null ? person.getPhone() : phone;
    }

    public void setPhone(String valeur) {
        this.phone = valeur;
        if (person != null) {
            person.setPhone(valeur);
        }
    }

    /**
     * L'adresse postale vient de la personne, comme le nom et le telephone :
     * une adresse appartient a quelqu'un, pas a un compte. Elle n'est pas
     * recopiee sur la fiche — aucun tri ne porte dessus, et la duplication de
     * l'identite est une dette qu'on ne creuse pas davantage.
     *
     * <p>Sans personne rattachee — une fiche anterieure a {@code V12} — il n'y
     * a nulle part ou l'ecrire : l'ecriture est alors <strong>refusee</strong>
     * plutot que silencieusement perdue, car une adresse saisie qui disparait
     * est pire que pas d'adresse du tout.</p>
     */
    public String getAddress() {
        return person != null ? person.getAddress() : null;
    }

    public void setAddress(String valeur) {
        if (person == null) {
            throw new IllegalStateException(
                    "Cette fiche n'est rattachee a aucune personne : son adresse ne peut pas etre enregistree.");
        }
        person.setAddress(valeur);
    }

    /**
     * Recopie l'identite de la personne dans les colonnes de la fiche. A appeler
     * apres avoir rattache une fiche a une personne existante : sans cela, les
     * listes triees continueraient d'afficher l'ancien nom.
     */
    /**
     * La valeur reellement ecrite dans la colonne de la fiche, sans passer par
     * la personne. C'est elle que voient les tris SQL — et c'est donc elle
     * qu'il faut regarder pour verifier que la recopie a bien eu lieu.
     */
    public String nomEnColonne() {
        return lastName;
    }

    public String prenomEnColonne() {
        return firstName;
    }

    public void reprendreIdentite() {
        if (person != null) {
            this.firstName = person.getFirstName();
            this.lastName = person.getLastName();
            this.phone = person.getPhone();
        }
    }

    @Email(message = "Adresse e-mail invalide")
    @NotBlank(message = "L'adresse e-mail est obligatoire")
    @Column(nullable = false, length = 180)
    private String email;

    @Column(length = 40)
    private String phone;

    /**
     * L'indemnite horaire de volontariat, <strong>en centimes</strong>.
     *
     * <h2>Pourquoi en centimes, et pourquoi ici</h2>
     * En centimes comme tout montant de cette base : 14,50 EUR ne se represente
     * pas exactement en virgule flottante, et une indemnite se discute au
     * centime. Sur le moniteur parce que le club a demande qu'elle se regle sur
     * sa fiche, et parce qu'elle varie d'une personne a l'autre — de 5 a 14 EUR
     * sur les conventions existantes.
     *
     * <p>Null vaut « pas de taux fixe » : la convention sort alors avec ses
     * heures mais sans montant, ce qui se voit, plutot qu'avec un zero, qui se
     * lirait comme une decision.</p>
     *
     * <p>Une limite assumee : une personne encadrant dans deux clubs n'a qu'un
     * seul taux. Le porter sur l'appartenance serait plus juste, mais
     * demanderait de le saisir club par club pour un cas qui ne s'est pas
     * presente. Le jour ou il se presentera, la colonne demenage.</p>
     *
     * <p><strong>Chiffree en base</strong> (<code>V37</code>) : la colonne est
     * du texte et contient « v1:… ». Le type Java, lui, ne change pas — le
     * reste du code manipule des centimes sans savoir que la valeur est
     * chiffree. Consequence a connaitre : plus de tri ni de filtre SQL sur ce
     * montant.</p>
     */
    @Convert(converter = fr.clubsportif.presences.security.MontantChiffreConverter.class)
    @Column(name = "hourly_rate_enc", length = 512)
    private Integer hourlyRateCents;

    /**
     * Le compte sur lequel l'indemnite de volontariat est versee.
     *
     * <h2>Celui du volontaire, pas celui du club</h2>
     * A ne pas confondre avec {@code Club.iban}, qui est le compte de
     * l'association. Celui-ci est la <strong>destination</strong> du virement,
     * et il appartient a la personne : elle est donc la mieux placee pour le
     * tenir a jour, et peut le faire elle-meme depuis son profil. Un gerant de
     * club ou un administrateur systeme le peut aussi, depuis sa fiche — pour
     * celui qui ne s'y retrouve pas seul.
     *
     * <p><strong>Chiffre en base</strong> : c'est la donnee dont la fuite
     * ferait le plus de degats parmi celles que cette application detient.</p>
     */
    @Convert(converter = fr.clubsportif.presences.security.ChiffreConverter.class)
    @Column(name = "payout_iban_enc", length = 512)
    private String payoutIban;

    /** Null tant que le moniteur n'a pas suivi son lien d'inscription. */
    @Column(name = "password_hash", length = 100)
    private String passwordHash;

    @Column(nullable = false)
    private boolean enabled = true;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    /**
     * Date d'archivage, ou null pour un compte en service.
     *
     * <p>Archiver, c'est la suppression d'un moniteur qui a servi : le compte
     * sort de tous les écrans et ne se connecte plus, mais la ligne reste pour
     * que son registre de présence continue de dire qui a presté — la paie et
     * les conventions de volontariat en dépendent. Voir
     * {@code MonitorService.delete} et {@code V42}.</p>
     */
    @Column(name = "archived_at")
    private Instant archivedAt;

    public boolean isArchive() {
        return archivedAt != null;
    }

    @Column(name = "last_login_at")
    private Instant lastLoginAt;

    /**
     * Date de la derniere photo de profil deposee, ou null si le moniteur n'en a
     * pas. Permet de savoir qu'une photo existe, et d'en versionner l'URL, sans
     * jamais charger les octets stockes dans {@code monitor_photo}.
     */
    @Column(name = "photo_updated_at")
    private Instant photoUpdatedAt;

    /**
     * Derniere ouverture de l'ecran des notifications. Tout evenement de compte
     * posterieur est considere comme non lu, et compte dans la pastille de la
     * cloche. Null tant que le moniteur n'a jamais ouvert l'ecran : tout est
     * alors nouveau.
     */
    @Column(name = "notifications_seen_at")
    private Instant notificationsSeenAt;

    // ------------------------------------------------------- appartenances

    /**
     * L'appartenance en cours : celle du club selectionne, ou la premiere a
     * defaut. Null pour un compte qui n'est encore rattache a aucun club — l'etat
     * normal d'un moniteur qui vient d'etre cree.
     */
    public ClubMembership activeMembership() {
        if (memberships == null || memberships.isEmpty()) {
            return null;
        }
        if (activeClubId != null) {
            for (ClubMembership membership : memberships) {
                if (activeClubId.equals(membership.getClubId())) {
                    return membership;
                }
            }
        }
        return memberships.get(0);
    }

    /** L'appartenance a un club precis, ou null si le moniteur n'y est pas. */
    public ClubMembership membershipIn(Long clubId) {
        if (clubId == null || memberships == null) {
            return null;
        }
        for (ClubMembership membership : memberships) {
            if (clubId.equals(membership.getClubId())) {
                return membership;
            }
        }
        return null;
    }

    public ClubMembership membershipIn(Club club) {
        return club == null ? null : membershipIn(club.getId());
    }

    public boolean belongsTo(Long clubId) {
        return membershipIn(clubId) != null;
    }

    /** Rattache le moniteur a un club, ou renvoie l'appartenance existante. */
    public ClubMembership join(Club club) {
        ClubMembership existing = membershipIn(club);
        if (existing != null) {
            return existing;
        }
        ClubMembership membership = new ClubMembership();
        membership.setMonitor(this);
        membership.setClub(club);
        memberships.add(membership);
        if (activeClubId == null) {
            activeClubId = club.getId();
        }
        return membership;
    }

    // --------------------------------------- vue du club en cours (derivee)

    /** Club en cours. Aucun accesseur ne le fixe : il suit {@link #activeClubId}. */
    public Club getClub() {
        ClubMembership membership = activeMembership();
        return membership == null ? null : membership.getClub();
    }

    /**
     * Groupe de <strong>rattachement</strong> dans le club en cours.
     *
     * <p>Ce n'est plus le seul groupe encadre : voir {@link #getMesGroupes()}.
     * Il reste la valeur par defaut des ecrans qui doivent en ouvrir un sans
     * qu'on le leur demande.</p>
     */
    public TrainingGroup getGroup() {
        ClubMembership membership = activeMembership();
        return membership == null ? null : membership.getGroup();
    }

    /**
     * Tous les groupes encadres dans le club en cours, rattachement d'abord.
     *
     * <h2>Pourquoi les ecrans en ont besoin</h2>
     * Un moniteur peut encadrer le dimanche et le mardi. Les droits le savent
     * depuis {@code MonitorPrincipal}, mais aucun ecran ne le proposait : la
     * feuille d'appel, « Mes eleves », « Ma presence » et les statistiques
     * ouvraient tous le rattachement, sans porte vers l'autre. Le droit
     * existait, le chemin manquait — ce qui revient au meme pour celui qui
     * cherche ses eleves du mardi.
     *
     * <p>L'ordre n'est pas indifferent : le rattachement en tete, puis les
     * autres par nom. Sans tri, l'ensemble d'Hibernate rendrait un ordre
     * different a chaque requete, et le selecteur changerait de disposition
     * sous les doigts.</p>
     */
    public java.util.List<TrainingGroup> getMesGroupes() {
        ClubMembership membership = activeMembership();
        if (membership == null) {
            return java.util.List.of();
        }
        java.util.List<TrainingGroup> autres = new java.util.ArrayList<>(membership.getExtraGroups());
        autres.sort(java.util.Comparator.comparing(TrainingGroup::getName,
                java.util.Comparator.nullsLast(String::compareToIgnoreCase)));

        java.util.List<TrainingGroup> tous = new java.util.ArrayList<>();
        if (membership.getGroup() != null) {
            tous.add(membership.getGroup());
        }
        tous.addAll(autres);
        return tous;
    }

    /**
     * Role en vigueur. L'administrateur systeme l'emporte partout : son role ne
     * depend d'aucun club.
     */
    public Role getRole() {
        if (sysadmin) {
            return Role.SYSADMIN;
        }
        ClubMembership membership = activeMembership();
        return membership == null ? Role.MONITOR : membership.getRole();
    }

    /** Statistiques de tous les groupes, dans le club en cours. */
    public boolean isStatsAllGroups() {
        ClubMembership membership = activeMembership();
        return membership != null && membership.isStatsAllGroups();
    }

    /** Acces au module Cours, dans le club en cours. */
    public boolean isModuleCours() {
        ClubMembership membership = activeMembership();
        return membership != null && membership.isModuleCours();
    }

    public boolean isAdmin() {
        Role role = getRole();
        return role != null && role.isAdmin();
    }

    /** Responsable du groupe qu'il encadre dans le club en cours. */
    public boolean isGroupResponsible() {
        ClubMembership membership = activeMembership();
        return membership != null && membership.isGroupResponsible();
    }

    // ------------------------------------------------------------- identite

    public String getFullName() {
        return getFirstName() + " " + getLastName();
    }

    /**
     * Clubs de la personne, en une ligne : « Ciney, Namur ». Vide si elle n'est
     * rattachee nulle part.
     */
    public String getClubNames() {
        if (memberships == null || memberships.isEmpty()) {
            return "";
        }
        return memberships.stream()
                .map(ClubMembership::getClub)
                .filter(Objects::nonNull)
                .map(Club::getName)
                .collect(Collectors.joining(", "));
    }

    /**
     * Libelle des listes de choix : prenom, nom, et clubs deja frequentes. C'est
     * ce dernier point qui compte au moment d'ajouter quelqu'un — il dit si l'on
     * accueille une personne de la maison ou quelqu'un d'un autre club, et evite
     * de confondre deux homonymes.
     */
    public String getNameWithClubs() {
        String clubs = getClubNames();
        return getFullName() + (clubs.isEmpty() ? " — aucun club" : " — " + clubs);
    }

    public String getInitials() {
        String prenom = getFirstName();
        String nom = getLastName();
        String a = prenom == null || prenom.isBlank() ? "" : prenom.substring(0, 1);
        String b = nom == null || nom.isBlank() ? "" : nom.substring(0, 1);
        return (a + b).toUpperCase();
    }

    // ---------------------------------------------------------------- grade

    /**
     * Le grade se lit sur la personne, et ne s'ecrit pas ici : il se saisit la
     * ou on le constate, sur la fiche de l'eleve. Un moniteur qui n'a pas de
     * fiche eleve peut malgre tout en avoir un — c'est la personne qui le porte.
     */
    public Belt getBelt() {
        return person == null ? null : person.getBelt();
    }

    public BeltCategory getBeltCategory() {
        return person == null ? null : person.getBeltCategory();
    }

    public String getBeltLabel() {
        return person == null ? "Grade non renseigne" : person.getBeltLabel();
    }

    /** Grade connu, quel qu'il soit. A distinguer de « n'est pas ceinture noire ». */
    public boolean hasBelt() {
        return person != null && person.hasBelt();
    }

    public boolean isBlackBelt() {
        return person != null && person.isBlackBelt();
    }

    /** Une photo de profil a ete deposee. */
    public boolean hasPhoto() {
        return photoUpdatedAt != null;
    }

    /**
     * La version de la photo, pour le parametre {@code v} de son URL.
     *
     * <p>Sans elle, le navigateur garde l'ancienne image en cache — la reponse
     * est cachee trente jours — et une photo qu'on vient de changer ne change
     * pas a l'ecran. {@code Student} avait deja cet accesseur ; les moniteurs
     * ne l'avaient pas, et c'est pour cela que leur photo n'apparaissait
     * qu'en haut de l'ecran, la ou le principal fournissait la version.</p>
     */
    public Long getPhotoVersion() {
        return photoUpdatedAt == null ? null : photoUpdatedAt.toEpochMilli();
    }

    /** Le compte a ete active (lien d'inscription utilise). */
    public boolean isRegistered() {
        return passwordHash != null && !passwordHash.isBlank();
    }

    // ----------------------------------------------------------- accesseurs

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public List<ClubMembership> getMemberships() {
        return memberships;
    }

    public void setMemberships(List<ClubMembership> memberships) {
        this.memberships = memberships;
    }

    public Long getActiveClubId() {
        return activeClubId;
    }

    public void setActiveClubId(Long activeClubId) {
        this.activeClubId = activeClubId;
    }

    public boolean isSysadmin() {
        return sysadmin;
    }

    public void setSysadmin(boolean sysadmin) {
        this.sysadmin = sysadmin;
    }

    public boolean isBoardMember() {
        return boardMember;
    }

    public void setBoardMember(boolean boardMember) {
        this.boardMember = boardMember;
    }

    public Person getPerson() {
        return person;
    }

    public void setPerson(Person person) {
        this.person = person;
    }

    public String getEmail() {
        return email;
    }

    public void setEmail(String email) {
        this.email = email;
    }

    public Integer getHourlyRateCents() {
        return hourlyRateCents;
    }

    public void setHourlyRateCents(Integer hourlyRateCents) {
        this.hourlyRateCents = hourlyRateCents;
    }

    public String getPayoutIban() {
        return payoutIban;
    }

    public void setPayoutIban(String payoutIban) {
        this.payoutIban = payoutIban;
    }

    public String getPasswordHash() {
        return passwordHash;
    }

    public void setPasswordHash(String passwordHash) {
        this.passwordHash = passwordHash;
    }

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }

    public Instant getArchivedAt() {
        return archivedAt;
    }

    public void setArchivedAt(Instant archivedAt) {
        this.archivedAt = archivedAt;
    }

    public Instant getLastLoginAt() {
        return lastLoginAt;
    }

    public void setLastLoginAt(Instant lastLoginAt) {
        this.lastLoginAt = lastLoginAt;
    }

    public Instant getPhotoUpdatedAt() {
        return photoUpdatedAt;
    }

    public void setPhotoUpdatedAt(Instant photoUpdatedAt) {
        this.photoUpdatedAt = photoUpdatedAt;
    }

    public Instant getNotificationsSeenAt() {
        return notificationsSeenAt;
    }

    public void setNotificationsSeenAt(Instant notificationsSeenAt) {
        this.notificationsSeenAt = notificationsSeenAt;
    }
}
