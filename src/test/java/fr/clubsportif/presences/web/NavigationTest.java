package fr.clubsportif.presences.web;

import fr.clubsportif.presences.domain.Club;
import fr.clubsportif.presences.domain.Monitor;
import fr.clubsportif.presences.domain.Role;
import fr.clubsportif.presences.domain.TrainingGroup;
import fr.clubsportif.presences.security.MonitorPrincipal;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Le menu : chacun voit ce qu'il a le droit d'ouvrir, et rien deux fois.
 *
 * <p>Ces tests verrouillent les deux promesses de la navigation : aucun lien
 * qui menerait a « Acces refuse », et aucune destination en double.</p>
 */
class NavigationTest {

    private static Club club() {
        Club club = new Club();
        club.setId(1L);
        club.setName("Ciney");
        return club;
    }

    private static TrainingGroup groupe(Club club) {
        TrainingGroup group = new TrainingGroup();
        group.setId(100L);
        group.setClub(club);
        group.setName("Ados");
        return group;
    }

    /** Une personne du club, avec ou sans groupe, avec le role donne. */
    private static MonitorPrincipal personne(Role role, boolean avecGroupe, boolean sysadmin) {
        Club club = club();
        Monitor moniteur = new Monitor();
        moniteur.setId(10L);
        moniteur.setFirstName("Alex");
        moniteur.setLastName("Martin");
        moniteur.setEmail("alex@example.test");
        moniteur.setSysadmin(sysadmin);
        var appartenance = moniteur.join(club);
        appartenance.setRole(role);
        if (avecGroupe) {
            appartenance.setGroup(groupe(club));
        }
        moniteur.setActiveClubId(club.getId());
        return new MonitorPrincipal(moniteur);
    }

    private static List<String> urls(Navigation.Menu menu) {
        List<String> urls = new ArrayList<>();
        for (Navigation.Rubrique rubrique : menu.rubriques()) {
            for (Navigation.Lien lien : rubrique.liens()) {
                urls.add(lien.url());
            }
        }
        return urls;
    }

    @Test
    void unMoniteurNeVoitNiAdministrationNiComptabilite() {
        List<String> urls = urls(Navigation.pour(personne(Role.MONITOR, true, false), "/appel", false));

        assertTrue(urls.contains("/appel"));
        assertTrue(urls.contains("/eleves"));
        assertTrue(urls.contains("/stages"));
        assertFalse(urls.stream().anyMatch(u -> u.startsWith("/admin")), urls.toString());
        assertFalse(urls.contains("/compta"), urls.toString());
        assertFalse(urls.contains("/ca"), urls.toString());
        assertFalse(urls.contains("/mes-moniteurs"), urls.toString());
    }

    @Test
    void sansGroupeIlNyAPasDAppel() {
        List<String> urls = urls(Navigation.pour(personne(Role.MONITOR, false, false), "/", false));

        assertFalse(urls.contains("/appel"), urls.toString());
        assertTrue(urls.contains("/stages"), "ce qui est ouvert a tout le club reste visible");
    }

    @Test
    void unGerantVoitLAdministrationSansLeSysteme() {
        List<String> urls = urls(Navigation.pour(personne(Role.CLUB_ADMIN, true, false), "/admin", true));

        assertTrue(urls.contains("/admin/moniteurs"));
        assertTrue(urls.contains("/compta"));
        assertTrue(urls.contains("/mes-moniteurs"));
        assertFalse(urls.contains("/admin/systeme"), "reserve a l'administrateur systeme");
        assertFalse(urls.contains("/admin/plan-comptable"), "reserve a l'administrateur systeme");
    }

    @Test
    void leSysadminVoitToutEtRienEnDouble() {
        Navigation.Menu menu = Navigation.pour(personne(Role.CLUB_ADMIN, true, true), "/admin", true);
        List<String> urls = urls(menu);

        assertTrue(urls.contains("/admin/systeme"));
        assertTrue(urls.contains("/admin/plan-comptable"));
        assertTrue(urls.contains("/ca"));

        Set<String> uniques = new HashSet<>(urls);
        assertEquals(uniques.size(), urls.size(), "une destination en double dans le menu : " + urls);
        for (String url : urls) {
            assertTrue(url.startsWith("/") && !url.startsWith("//"), "adresse interne attendue : " + url);
        }
    }

    @Test
    void aucunLibelleNApparaitDeuxFois() {
        Navigation.Menu menu = Navigation.pour(personne(Role.CLUB_ADMIN, true, true), "/", true);
        List<String> libelles = new ArrayList<>();
        for (Navigation.Rubrique rubrique : menu.rubriques()) {
            for (Navigation.Lien lien : rubrique.liens()) {
                libelles.add(lien.libelle());
            }
        }
        assertEquals(new HashSet<>(libelles).size(), libelles.size(),
                "deux liens portent le meme nom : " + libelles);
    }

    @Test
    void leLienActifEstLePlusPrecis() {
        Navigation.Menu menu = Navigation.pour(personne(Role.CLUB_ADMIN, true, true), "/admin/moniteurs/12", true);
        assertEquals("/admin/moniteurs", menu.urlActive(), "et non le tableau de bord, /admin");
        assertEquals("Gérer les personnes", menu.rubriqueActive().titre());

        assertEquals("/admin", Navigation.pour(personne(Role.CLUB_ADMIN, true, true), "/admin", true).urlActive());
        assertNull(Navigation.pour(personne(Role.MONITOR, true, false), "/", false).urlActive(),
                "l'accueil n'est pas un lien de rubrique");
        assertNull(Navigation.pour(personne(Role.MONITOR, true, false), "/appelx", false).urlActive(),
                "« /appelx » n'est pas sous « /appel »");
    }
}
