package fr.clubsportif.presences.service;

import fr.clubsportif.presences.domain.ClubMembership;
import fr.clubsportif.presences.domain.Monitor;
import fr.clubsportif.presences.domain.Person;
import fr.clubsportif.presences.domain.Role;
import fr.clubsportif.presences.domain.Student;
import fr.clubsportif.presences.domain.TrainingGroup;
import fr.clubsportif.presences.repository.ClubMembershipRepository;
import fr.clubsportif.presences.repository.StudentRepository;
import fr.clubsportif.presences.security.AccessGuard;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Les personnes d'un club, eleves et moniteurs confondus.
 *
 * <h2>Pas un troisieme annuaire</h2>
 * « Eleve » et « moniteur » sont des fiches, pas des identites. La meme
 * personne peut suivre un cours et en encadrer un autre : elle ne doit
 * apparaitre qu'une fois. Il n'existe pas de fiche « professeur » a cote :
 * celui qui encadre est un moniteur, avec le role que le club lui a donne.
 *
 * <h2>Qui y figure</h2>
 * Toutes les inscriptions du club, y compris les eleves retires, et toutes
 * les appartenances non archivees, y compris un compte desactive ou sans
 * groupe. Un moniteur archive a quitte le club : il n'est plus membre.
 */
@Service
public class MembreService {

    /**
     * Une personne, telle qu'elle se presente dans ce club.
     *
     * <p>{@code clef} reunit les fiches qui designent la meme personne. Sans
     * personne rattachee — une sauvegarde anterieure — la fiche reste seule :
     * rien ne permet de savoir que deux homonymes sont la meme personne.</p>
     */
    public record Fiche(
            String clef,
            Long personId,
            Long studentId,
            Long monitorId,
            String prenom,
            String nomFamille,
            String nom,
            String roles,
            String groupe,
            Set<Long> groupes,
            boolean enActivite,
            String statut) {

        public String getNom() {
            return nom;
        }

        public String getRoles() {
            return roles;
        }

        public String getGroupe() {
            return groupe == null || groupe.isBlank() ? "—" : groupe;
        }

        public String getStatut() {
            return statut;
        }

        public boolean isActif() {
            return enActivite;
        }

        public Long getStudentId() {
            return studentId;
        }

        public Long getMonitorId() {
            return monitorId;
        }

        /** Ce que le formulaire de cotisation envoie : personne, eleve ou moniteur. */
        public String getCible() {
            if (personId != null) {
                return "personne";
            }
            return studentId != null ? "eleve" : "moniteur";
        }

        public Long getCibleId() {
            if (personId != null) {
                return personId;
            }
            return studentId != null ? studentId : monitorId;
        }

        /**
         * Le filtre « un groupe » ne garde que ceux qui y sont rattaches.
         * Sans filtre, tout le monde reste, y compris qui n'a aucun groupe.
         */
        public boolean concerne(Long groupId) {
            return groupId == null || groupes.contains(groupId);
        }
    }

    private final StudentRepository students;
    private final ClubMembershipRepository memberships;
    private final AccessGuard guard;

    public MembreService(StudentRepository students,
                         ClubMembershipRepository memberships,
                         AccessGuard guard) {
        this.students = students;
        this.memberships = memberships;
        this.guard = guard;
    }

    /** Tout le club, ou seulement un groupe. Les personnes sans groupe restent si aucun groupe n'est choisi. */
    @Transactional(readOnly = true)
    public List<Fiche> duClub(Long clubId, Long groupId) {
        guard.requireClubAccess(clubId);

        Map<String, Accu> parClef = new LinkedHashMap<>();
        for (Student eleve : students.inscritsDuClub(clubId)) {
            accumuler(parClef, eleve).eleves.add(eleve);
        }
        for (ClubMembership appartenance : memberships.activesDuClub(clubId)) {
            Monitor moniteur = appartenance.getMonitor();
            if (moniteur == null || moniteur.isArchive()) {
                continue;
            }
            Accu accu = accumuler(parClef, moniteur);
            accu.monitor = moniteur;
            accu.appartenance = appartenance;
        }

        List<Fiche> fiches = new ArrayList<>();
        for (Accu accu : parClef.values()) {
            Fiche fiche = accu.fiche();
            if (fiche.concerne(groupId)) {
                fiches.add(fiche);
            }
        }
        fiches.sort(Comparator
                .comparing((Fiche f) -> texte(f.nomFamille()), String.CASE_INSENSITIVE_ORDER)
                .thenComparing(f -> texte(f.prenom()), String.CASE_INSENSITIVE_ORDER));
        return fiches;
    }

    /**
     * Quelqu'un qui a paye puis quitte le club : il n'a plus de fiche active
     * ici, mais la saison passee doit encore dire qu'il avait paye.
     */
    public Fiche parti(Person person, Student eleve) {
        String prenom;
        String nom;
        Long personId;
        if (person != null) {
            prenom = person.getFirstName();
            nom = person.getLastName();
            personId = person.getId();
        } else if (eleve != null) {
            prenom = eleve.getFirstName();
            nom = eleve.getLastName();
            personId = eleve.getPerson() == null ? null : eleve.getPerson().getId();
        } else {
            prenom = "";
            nom = "";
            personId = null;
        }
        Long studentId = eleve == null ? null : eleve.getId();
        Set<Long> groupes = new LinkedHashSet<>();
        String groupe = "—";
        if (eleve != null && eleve.getGroup() != null) {
            if (eleve.getGroup().getId() != null) {
                groupes.add(eleve.getGroup().getId());
            }
            if (eleve.getGroup().getName() != null && !eleve.getGroup().getName().isBlank()) {
                groupe = eleve.getGroup().getName();
            }
        }
        String clef = personId != null ? "p" + personId : (studentId != null ? "s" + studentId : "x");
        String roles = eleve != null ? "Élève" : "Moniteur";
        return new Fiche(clef, personId, studentId, null,
                texte(prenom), texte(nom), nomComplet(prenom, nom),
                roles, groupe, Set.copyOf(groupes), false, "Parti");
    }

    private Accu accumuler(Map<String, Accu> parClef, Student eleve) {
        Accu accu = parClef.computeIfAbsent(clef(eleve.getPerson(), "s" + eleve.getId()), k -> new Accu());
        if (accu.person == null) {
            accu.person = eleve.getPerson();
        }
        return accu;
    }

    private Accu accumuler(Map<String, Accu> parClef, Monitor moniteur) {
        Accu accu = parClef.computeIfAbsent(clef(moniteur.getPerson(), "m" + moniteur.getId()), k -> new Accu());
        if (accu.person == null) {
            accu.person = moniteur.getPerson();
        }
        return accu;
    }

    private static String clef(Person person, String secours) {
        return person != null && person.getId() != null ? "p" + person.getId() : secours;
    }

    private static final class Accu {
        private Person person;
        private final List<Student> eleves = new ArrayList<>();
        private Monitor monitor;
        private ClubMembership appartenance;

        private Fiche fiche() {
            Student eleve = elevePrefere();
            String prenom;
            String nom;
            if (person != null) {
                prenom = person.getFirstName();
                nom = person.getLastName();
            } else if (eleve != null) {
                prenom = eleve.getFirstName();
                nom = eleve.getLastName();
            } else {
                prenom = monitor.getFirstName();
                nom = monitor.getLastName();
            }

            boolean eleveActif = false;
            for (Student candidat : eleves) {
                if (candidat.isActive()) {
                    eleveActif = true;
                    break;
                }
            }
            boolean moniteurActif = monitor != null && monitor.isEnabled() && !monitor.isArchive();

            String statut;
            if (eleveActif || moniteurActif) {
                statut = "Actif";
            } else if (monitor != null && !monitor.isRegistered() && !monitor.isArchive()) {
                statut = "Invitation en attente";
            } else if (eleve != null && monitor == null) {
                statut = "Retiré";
            } else if (monitor != null && !monitor.isEnabled()) {
                statut = "Désactivé";
            } else {
                statut = "Inactif";
            }

            List<String> roles = new ArrayList<>();
            if (!eleves.isEmpty()) {
                roles.add("Élève");
            }
            if (appartenance != null && appartenance.getRole() != null) {
                roles.add(appartenance.getRole().getLabel());
            }
            if (monitor != null && monitor.isSysadmin()
                    && (appartenance == null || appartenance.getRole() != Role.SYSADMIN)) {
                roles.add(Role.SYSADMIN.getLabel());
            }
            if (roles.isEmpty()) {
                roles.add("Membre");
            }

            LinkedHashSet<String> noms = new LinkedHashSet<>();
            LinkedHashSet<Long> ids = new LinkedHashSet<>();
            for (Student candidat : eleves) {
                retenir(noms, ids, candidat.getGroup());
            }
            if (appartenance != null) {
                for (TrainingGroup groupe : appartenance.getGroupesEncadres()) {
                    retenir(noms, ids, groupe);
                }
            }

            Long personId = person == null ? null : person.getId();
            String clef = personId != null
                    ? "p" + personId
                    : (eleve != null ? "s" + eleve.getId() : "m" + monitor.getId());
            String groupe = noms.isEmpty() ? "—" : String.join(" · ", noms);
            return new Fiche(clef, personId,
                    eleve == null ? null : eleve.getId(),
                    monitor == null ? null : monitor.getId(),
                    texte(prenom), texte(nom), nomComplet(prenom, nom),
                    String.join(" · ", roles), groupe, Set.copyOf(ids),
                    eleveActif || moniteurActif, statut);
        }

        private Student elevePrefere() {
            Student secours = null;
            for (Student candidat : eleves) {
                if (candidat.isActive()) {
                    return candidat;
                }
                if (secours == null) {
                    secours = candidat;
                }
            }
            return secours;
        }

        private static void retenir(Set<String> noms, Set<Long> ids, TrainingGroup groupe) {
            if (groupe == null) {
                return;
            }
            if (groupe.getId() != null) {
                ids.add(groupe.getId());
            }
            if (groupe.getName() != null && !groupe.getName().isBlank()) {
                noms.add(groupe.getName());
            }
        }
    }

    private static String nomComplet(String prenom, String nom) {
        String p = texte(prenom);
        String n = texte(nom);
        if (p.isEmpty()) {
            return n;
        }
        return n.isEmpty() ? p : p + " " + n;
    }

    private static String texte(String valeur) {
        return valeur == null ? "" : valeur.trim();
    }
}
