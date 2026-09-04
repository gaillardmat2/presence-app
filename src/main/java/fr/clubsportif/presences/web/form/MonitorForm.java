package fr.clubsportif.presences.web.form;

import fr.clubsportif.presences.domain.Club;
import fr.clubsportif.presences.domain.ClubMembership;
import fr.clubsportif.presences.domain.Monitor;
import fr.clubsportif.presences.domain.Role;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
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

    @NotNull(message = "Le role est obligatoire")
    private Role role = Role.MONITOR;

    private boolean enabled = true;

    /** Acces aux statistiques de tous les groupes, sans droits d'administration. */
    private boolean statsAllGroups = false;

    /** Envoyer le lien d'inscription juste apres la creation. */
    private boolean sendInvitation = true;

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
        form.setRole(membership == null ? Role.MONITOR : membership.getRole());
        form.setEnabled(monitor.isEnabled());
        form.setStatsAllGroups(membership != null && membership.isStatsAllGroups());
        form.setSendInvitation(false);
        return form;
    }
}
