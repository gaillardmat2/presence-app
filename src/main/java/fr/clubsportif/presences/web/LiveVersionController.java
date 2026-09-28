package fr.clubsportif.presences.web;

import fr.clubsportif.presences.security.AccessGuard;
import fr.clubsportif.presences.service.SharedPageVersionService;
import fr.clubsportif.presences.service.SurveyService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * Empreintes JSON pour le rafraichissement des ecrans partages.
 *
 * <p>La feuille d'appel a son propre endpoint (saisie locale a proteger). Ici,
 * les listes et fiches sans brouillon local se rechargent toutes seules quand
 * l'empreinte change.</p>
 */
@RestController
@RequestMapping("/live")
public class LiveVersionController {

    private final SharedPageVersionService versions;
    private final SurveyService sondages;
    private final AccessGuard guard;

    public LiveVersionController(SharedPageVersionService versions,
                                 SurveyService sondages,
                                 AccessGuard guard) {
        this.versions = versions;
        this.sondages = sondages;
        this.guard = guard;
    }

    @GetMapping("/eleves")
    public Map<String, String> eleves(@RequestParam("groupe") Long groupId) {
        guard.requireGroupAccess(groupId);
        return Map.of("empreinte", versions.elevesDuGroupe(groupId));
    }

    @GetMapping("/eleves/{id}")
    public Map<String, String> ficheEleve(@PathVariable Long id) {
        guard.requireStudentAccess(id);
        return Map.of("empreinte", versions.ficheEleve(id));
    }

    @GetMapping("/sondages/{id}")
    public Map<String, String> sondage(@PathVariable Long id) {
        sondages.require(id);
        return Map.of("empreinte", versions.sondage(id));
    }
}
