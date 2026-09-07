package fr.clubsportif.presences.security;

import fr.clubsportif.presences.domain.Club;
import fr.clubsportif.presences.domain.Monitor;
import fr.clubsportif.presences.domain.Role;
import fr.clubsportif.presences.domain.TrainingGroup;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Une personne qui encadre dans deux clubs.
 *
 * <p>Le principal lisait ses droits dans le club <em>en cours</em>. Consequence
 * vue a l'usage : inscrire un eleve dans le second club echouait en 403, sans
 * autre explication, tant que le selecteur n'avait pas bascule. Les droits se
 * lisent maintenant dans l'appartenance au club concerne, et ce test le
 * verrouille : c'est le genre de regression qu'on ne remarque qu'en production,
 * parce qu'un seul utilisateur sur dix a deux clubs.</p>
 */
class MultiClubAccessTest {

    private static Club club(long id, String nom) {
        Club club = new Club();
        club.setId(id);
        club.setName(nom);
        return club;
    }

    private static TrainingGroup groupe(long id, Club club, String nom) {
        TrainingGroup group = new TrainingGroup();
        group.setId(id);
        group.setClub(club);
        group.setName(nom);
        return group;
    }

    /** Gerante a Ciney, simple monitrice a Namur. */
    private MonitorPrincipal deuxClubs() {
        Club ciney = club(1L, "Ciney");
        Club namur = club(2L, "Namur");

        Monitor moniteur = new Monitor();
        moniteur.setId(10L);
        moniteur.setFirstName("Alex");
        moniteur.setLastName("Martin");
        moniteur.setEmail("alex@example.test");

        var aCiney = moniteur.join(ciney);
        aCiney.setRole(Role.CLUB_ADMIN);
        aCiney.setGroup(groupe(100L, ciney, "Ados"));

        var aNamur = moniteur.join(namur);
        aNamur.setRole(Role.MONITOR);
        aNamur.setGroup(groupe(200L, namur, "Adultes"));

        // Club en cours : Namur, celui ou elle n'est que monitrice.
        moniteur.setActiveClubId(namur.getId());
        return new MonitorPrincipal(moniteur);
    }

    @Test
    void lesDroitsSuiventLeClubConcerneEtNonLeClubAffiche() {
        MonitorPrincipal principal = deuxClubs();

        assertTrue(principal.isAdminIn(1L), "gerante a Ciney, meme si Namur est affiche");
        assertFalse(principal.isAdminIn(2L), "simple monitrice a Namur");
        assertFalse(principal.isAdminIn(3L), "club auquel elle n'appartient pas");
    }

    /**
     * Le menu d'administration doit rester atteignable : le refuser parce que le
     * club affiche n'est pas celui qu'elle administre etait justement le piege.
     */
    @Test
    void lAutoriteEstLeRoleLePlusEtendu() {
        MonitorPrincipal principal = deuxClubs();
        boolean admin = principal.getAuthorities().stream()
                .anyMatch(a -> a.getAuthority().equals(Role.CLUB_ADMIN.authority()));
        assertTrue(admin, "administratrice quelque part : le menu doit s'ouvrir");
        assertTrue(principal.isAdminSomewhere());
    }

    @Test
    void ellePeutEncadrerUnGroupeDansChaqueClub() {
        MonitorPrincipal principal = deuxClubs();
        assertTrue(principal.encadre(100L));
        assertTrue(principal.encadre(200L));
        assertFalse(principal.encadre(300L));
        assertFalse(principal.encadre(null));
    }

    @Test
    void lesClubsAdministresNeContiennentQueCeuxQuElleAdministre() {
        MonitorPrincipal principal = deuxClubs();
        var administres = principal.administeredClubs();
        assertTrue(administres.size() == 1, "un seul club administre");
        assertTrue(administres.get(0).id().equals(1L));
        assertTrue(principal.isMultiClub(), "le selecteur doit apparaitre");
    }

    @Test
    void lAppartenanceSeLitParClub() {
        MonitorPrincipal principal = deuxClubs();
        assertNotNull(principal.accessIn(1L));
        assertNotNull(principal.accessIn(2L));
        assertNull(principal.accessIn(3L));
        assertNull(principal.accessIn(null));
        assertTrue(principal.belongsTo(1L));
        assertFalse(principal.belongsTo(3L));
    }

    /** Un sysadmin passe partout, y compris dans un club ou il n'est pas. */
    /**
     * Le piege qui a fait echouer l'enregistrement d'un responsable de groupe.
     *
     * <p>{@code Monitor.getGroup()} rend le groupe du club <em>affiche</em> —
     * celui que cette personne-la a selectionne pour elle-meme. Une
     * verification qui s'en sert pour dire « ce moniteur appartient-il a ce
     * groupe ? » compare le groupe d'un club au groupe d'un autre, et refuse.
     * La question se pose toujours dans le club du groupe concerne.</p>
     */
    @Test
    void leGroupeDUnMoniteurSeLitDansLeClubConcerneEtNonDansLeClubAffiche() {
        Club ciney = club(1L, "Ciney");
        Club namur = club(2L, "Namur");

        Monitor moniteur = new Monitor();
        moniteur.setId(10L);
        moniteur.setFirstName("Alex");
        moniteur.setLastName("Martin");

        moniteur.join(ciney).setGroup(groupe(100L, ciney, "Ados"));
        moniteur.join(namur).setGroup(groupe(200L, namur, "Adultes"));
        moniteur.setActiveClubId(namur.getId());

        // Le club affiche est Namur : c'est ce que rend l'accesseur derive.
        assertEquals(200L, moniteur.getGroup().getId(),
                "getGroup() suit le club affiche, et c'est bien son role");

        // Mais la question « est-elle rattachee au groupe Ados de Ciney ? » se
        // pose dans le club de ce groupe-la.
        assertEquals(100L, moniteur.membershipIn(ciney).getGroup().getId(),
                "l'appartenance au club concerne donne le bon groupe");
        assertEquals(200L, moniteur.membershipIn(namur).getGroup().getId());
    }

    @Test
    void leSysadminAdministrePartout() {
        Club ciney = club(1L, "Ciney");
        Monitor patron = new Monitor();
        patron.setId(1L);
        patron.setFirstName("Admin");
        patron.setLastName("Systeme");
        patron.setEmail("root@example.test");
        patron.setSysadmin(true);
        patron.join(ciney).setRole(Role.CLUB_ADMIN);

        MonitorPrincipal principal = new MonitorPrincipal(patron);
        assertTrue(principal.isAdminIn(1L));
        assertTrue(principal.isAdminIn(999L), "un club ou il n'a aucune appartenance");
    }
}
