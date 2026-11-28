package fr.clubsportif.presences.web.form;

import fr.clubsportif.presences.domain.Club;
import fr.clubsportif.presences.domain.ClubMembership;
import fr.clubsportif.presences.domain.Monitor;
import fr.clubsportif.presences.domain.Role;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

public class MonitorForm {

    private Long id;

    @NotNull(message = "Le club est obligatoire")
    private Long clubId;

    /** Un moniteur n'appartient qu'a un seul groupe. Null = aucun groupe. */
    private Long groupId;

    @NotBlank(message = "Le prenom est obligatoire")
    private String firstName;

    @NotBlank(message = "Le nom est obligatoire")
    private String lastName;

    @Email(message = "Adresse e-mail invalide")
    @NotBlank(message = "L'adresse e-mail est obligatoire")
    private String email;

    private String phone;

    /**
     * L'adresse postale, reprise de la personne. Elle ne sert qu'a nommer le
     * volontaire dans sa convention — d'ou sa presence sur cette fiche, et
     * nulle part ailleurs.
     */
    private String address;

    /**
     * L'indemnite horaire de volontariat, saisie en EUROS dans le formulaire et
     * convertie en centimes a l'enregistrement. Une chaine plutot qu'un nombre,
     * pour accepter « 6,50 » comme « 6.50 » et pour distinguer un champ vide —
     * pas de taux — d'un zero, qui serait une decision.
     */
    private String hourlyRate;

    /**
     * Le compte sur lequel l'indemnite est versee. Contrairement a l'indemnite
     * elle-meme, il n'est pas reserve aux gerants : la personne le modifie
     * aussi depuis son profil. Ici, c'est pour celui qui ne s'y retrouve pas
     * seul.
     */
    private String payoutIban;

    @NotNull(message = "Le role est obligatoire")
    private Role role = Role.MONITOR;

    private boolean enabled = true;

    /** Acces aux statistiques de tous les groupes, sans droits d'administration. */
    private boolean statsAllGroups = false;

    /** Acces au module Cours : consulter le programme et ecrire un retour. */
    private boolean moduleCours = false;

    /** Envoyer le lien d'inscription juste apres la creation. */
    private boolean sendInvitation = true;

    /**
     * Le grade, a la creation du compte seulement. Ensuite, c'est la carte
     * « Grade » de la fiche qui s'en charge, parce qu'elle tient l'historique
     * des passages.
     *
     * <h2>Pourquoi il fallait le saisir ici</h2>
     * La carte n'apparait qu'une fois le compte cree — elle lit un moniteur qui
     * n'existe pas encore. Or, dans un club qui reserve un jour aux ceintures
     * noires, cocher ce jour <em>a la creation</em> est refuse tant que le grade
     * est inconnu. On ne pouvait donc pas creer d'un coup la personne et le jour
     * qu'elle encadre : il fallait creer sans le jour, poser la ceinture, puis
     * rouvrir la fiche pour cocher le jour. Le grade est desormais ecrit
     * <strong>avant</strong> la verification des jours reserves.
     */
    private String beltCategory;

    private String belt;

    /**
     * Jours d'entrainement coches. Une liste de noms de {@link java.time.DayOfWeek},
     * telle que la rend un groupe de cases a cocher.
     */
    private java.util.List<String> days = new java.util.ArrayList<>();

    public java.util.Set<java.time.DayOfWeek> daysAsSet() {
        java.util.Set<java.time.DayOfWeek> jours = new java.util.LinkedHashSet<>();
        for (String nom : days) {
            for (java.time.DayOfWeek jour : fr.clubsportif.presences.domain.TrainingDays.ALLOWED) {
                if (jour.name().equals(nom)) {
                    jours.add(jour);
                }
            }
        }
        return jours;
    }

    public boolean hasDay(String nom) {
        return days.contains(nom);
    }


    /**
     * Formulaire d'edition dans un club donne. Role, groupe et acces aux
     * statistiques sont ceux de <strong>cette appartenance</strong> : le meme
     * moniteur peut etre administrateur ici et simple moniteur ailleurs.
     */
    public static MonitorForm of(Monitor monitor, Club club) {
        ClubMembership membership = monitor.membershipIn(club == null ? null : club.getId());
        MonitorForm form = new MonitorForm();
        form.setId(monitor.getId());
        form.setClubId(club == null ? null : club.getId());
        form.setGroupId(membership == null || membership.getGroup() == null
                ? null : membership.getGroup().getId());
        form.setFirstName(monitor.getFirstName());
        form.setLastName(monitor.getLastName());
        form.setEmail(monitor.getEmail());
        form.setPhone(monitor.getPhone());
        form.setAddress(monitor.getAddress());
        form.setHourlyRate(monitor.getHourlyRateCents() == null ? null
                : fr.clubsportif.presences.domain.Montants.format(monitor.getHourlyRateCents()));
        form.setPayoutIban(monitor.getPayoutIban());
        form.setRole(membership == null ? Role.MONITOR : membership.getRole());
        form.setEnabled(monitor.isEnabled());
        form.setStatsAllGroups(membership != null && membership.isStatsAllGroups());
        form.setModuleCours(membership != null && membership.isModuleCours());
        form.setSendInvitation(false);

        // Les jours ou cette personne encadre dans ce club-ci. L'appartenance
        // est deja chargee plus haut : la relire serait une requete de plus.
        if (membership != null) {
            form.setDays(new java.util.ArrayList<>(
                    membership.getDays().stream().map(Enum::name).toList()));
        }
        return form;
    }

    // ----------------------------------------------------------- accesseurs

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public Long getClubId() {
        return clubId;
    }

    public void setClubId(Long clubId) {
        this.clubId = clubId;
    }

    public Long getGroupId() {
        return groupId;
    }

    public void setGroupId(Long groupId) {
        this.groupId = groupId;
    }

    public String getFirstName() {
        return firstName;
    }

    public void setFirstName(String firstName) {
        this.firstName = firstName;
    }

    public String getLastName() {
        return lastName;
    }

    public void setLastName(String lastName) {
        this.lastName = lastName;
    }

    public String getEmail() {
        return email;
    }

    public void setEmail(String email) {
        this.email = email;
    }

    public String getPhone() {
        return phone;
    }

    public void setPhone(String phone) {
        this.phone = phone;
    }

    public String getAddress() {
        return address;
    }

    public void setAddress(String address) {
        this.address = address;
    }

    public String getHourlyRate() {
        return hourlyRate;
    }

    public void setHourlyRate(String hourlyRate) {
        this.hourlyRate = hourlyRate;
    }

    public String getPayoutIban() {
        return payoutIban;
    }

    public void setPayoutIban(String payoutIban) {
        this.payoutIban = payoutIban;
    }

    public Role getRole() {
        return role;
    }

    public void setRole(Role role) {
        this.role = role;
    }

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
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

    public boolean isSendInvitation() {
        return sendInvitation;
    }

    public void setSendInvitation(boolean sendInvitation) {
        this.sendInvitation = sendInvitation;
    }

    public String getBeltCategory() {
        return beltCategory;
    }

    public void setBeltCategory(String beltCategory) {
        this.beltCategory = beltCategory;
    }

    public String getBelt() {
        return belt;
    }

    public void setBelt(String belt) {
        this.belt = belt;
    }

    public java.util.List<String> getDays() {
        return days;
    }

    public void setDays(java.util.List<String> days) {
        this.days = days;
    }
}
