package fr.clubsportif.presences.web.admin;

import fr.clubsportif.presences.domain.Club;
import fr.clubsportif.presences.domain.Season;
import fr.clubsportif.presences.security.AccessGuard;
import fr.clubsportif.presences.service.ClubService;
import fr.clubsportif.presences.service.RegisterExportService;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.util.List;

/**
 * Le registre des presences d'un club, groupe par groupe.
 *
 * <p>Sous {@code /admin/**} : gerants de club et administrateur systeme. Le
 * registre d'un club entier montre les eleves de tous les groupes, y compris
 * ceux qu'on n'encadre pas — c'est exactement pour cela qu'il n'est pas sur
 * l'ecran du moniteur, qui garde son registre de groupe.</p>
 */
@Controller
@RequestMapping("/admin/registre")
public class AdminRegisterController {

    /** Garde-fou : au-dela, un classeur devient illisible et la requete, lourde. */
    private static final int JOURS_MAX = 460;

    private final RegisterExportService registre;
    private final ClubService clubService;
    private final AdminSupport support;
    private final AccessGuard guard;

    public AdminRegisterController(RegisterExportService registre,
                                   ClubService clubService,
                                   AdminSupport support,
                                   AccessGuard guard) {
        this.registre = registre;
        this.clubService = clubService;
        this.support = support;
        this.guard = guard;
    }

    @GetMapping
    public String page(@RequestParam(value = "club", required = false) Long clubId,
                       @RequestParam(value = "groupe", required = false) Long groupId,
                       @RequestParam(value = "du", required = false)
                       @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate du,
                       @RequestParam(value = "au", required = false)
                       @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate au,
                       Model model) {
        Club club = support.prepare(model, clubId);
        Periode periode = periode(du, au);
        verifierGroupe(club, groupId);

        model.addAttribute("groups", clubService.groupsOf(club));
        model.addAttribute("selectedGroupId", groupId);
        model.addAttribute("du", periode.du());
        model.addAttribute("au", periode.au());
        model.addAttribute("blocs", registre.registre(club.getId(), groupId, periode.du(), periode.au()));
        return "admin/registre";
    }

    @GetMapping("/export.xlsx")
    public ResponseEntity<byte[]> exporter(@RequestParam(value = "club", required = false) Long clubId,
                                           @RequestParam(value = "groupe", required = false) Long groupId,
                                           @RequestParam(value = "du", required = false)
                                           @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate du,
                                           @RequestParam(value = "au", required = false)
                                           @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate au) {
        Club club = support.resolveClub(clubId);
        Periode periode = periode(du, au);
        verifierGroupe(club, groupId);

        String quoi = groupId == null ? club.getName() : clubService.requireGroup(groupId).getName();
        byte[] classeur = registre.classeur(club,
                registre.registre(club.getId(), groupId, periode.du(), periode.au()),
                periode.du(), periode.au());

        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(
                        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .header("Content-Disposition", "attachment; filename=\""
                        + registre.nomDeFichier(quoi, periode.du(), periode.au()) + "\"")
                .body(classeur);
    }

    private record Periode(LocalDate du, LocalDate au) {
    }

    /**
     * La periode demandee, ou la saison en cours jusqu'a aujourd'hui.
     *
     * <p>Deux dates a l'envers sont remises dans l'ordre plutot que refusees :
     * l'erreur est evidente, et un message d'erreur ne vaut pas mieux qu'un
     * registre juste. Une periode trop longue, elle, est refusee — elle
     * produirait des centaines de colonnes.</p>
     */
    private Periode periode(LocalDate du, LocalDate auDemande) {
        LocalDate debut = du != null ? du : Season.debut(Season.courante());
        LocalDate fin = auDemande != null ? auDemande : LocalDate.now();
        if (fin.isBefore(debut)) {
            LocalDate echange = debut;
            debut = fin;
            fin = echange;
        }
        if (debut.plusDays(JOURS_MAX).isBefore(fin)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Periode trop longue : quinze mois au maximum.");
        }
        return new Periode(debut, fin);
    }

    /** Un groupe demande doit appartenir au club affiche, et nous etre accessible. */
    private void verifierGroupe(Club club, Long groupId) {
        if (groupId == null) {
            return;
        }
        guard.requireGroupAccess(groupId);
        var groupe = clubService.requireGroup(groupId);
        if (!groupe.getClub().getId().equals(club.getId())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "Ce groupe n'appartient pas a ce club");
        }
    }
}
