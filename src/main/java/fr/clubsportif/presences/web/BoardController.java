package fr.clubsportif.presences.web;

import fr.clubsportif.presences.domain.BoardCategory;
import fr.clubsportif.presences.domain.BoardDocument;
import fr.clubsportif.presences.domain.Club;
import fr.clubsportif.presences.security.CurrentUser;
import fr.clubsportif.presences.service.BoardDocumentService;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;

/**
 * Le depot du conseil d'administration.
 *
 * <p>Sous {@code /ca/**}, reserve par {@code SecurityConfig} au role CA et a
 * l'administrateur systeme. Le club, lui, se verifie dans le service.</p>
 */
@Controller
@RequestMapping("/ca")
public class BoardController {

    private final BoardDocumentService documents;
    private final CurrentUser currentUser;

    public BoardController(BoardDocumentService documents, CurrentUser currentUser) {
        this.documents = documents;
        this.currentUser = currentUser;
    }

    @GetMapping
    public String depot(@RequestParam(value = "club", required = false) Long clubId, Model model) {
        List<Club> clubs = documents.clubsVisibles();
        if (clubs.isEmpty()) {
            model.addAttribute("clubs", clubs);
            return "ca/depot-vide";
        }
        Club club = choisir(clubs, clubId);
        model.addAttribute("club", club);
        model.addAttribute("clubs", clubs);
        model.addAttribute("plusieursClubs", clubs.size() > 1);
        model.addAttribute("categories", BoardCategory.toutes());
        model.addAttribute("documents", documents.lister(club.getId()));
        model.addAttribute("tailleMax", BoardDocumentService.MAX_OCTETS / (1024 * 1024));
        return "ca/depot";
    }

    @PostMapping("/documents")
    public String deposer(@RequestParam("club") Long clubId,
                          @RequestParam("titre") String titre,
                          @RequestParam(value = "categorie", required = false) String categorie,
                          @RequestParam(value = "date", required = false)
                          @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
                          @RequestParam(value = "notes", required = false) String notes,
                          @RequestParam("fichier") MultipartFile fichier,
                          RedirectAttributes redirect) {
        try {
            BoardDocument document = documents.deposer(clubId, titre, categorie, date, notes,
                    fichier, currentUser.requireMonitor());
            redirect.addFlashAttribute("info", "« " + document.getTitle() + " » deposé.");
        } catch (ResponseStatusException e) {
            redirect.addFlashAttribute("error", e.getReason());
        }
        return "redirect:/ca?club=" + clubId;
    }

    /**
     * Ouvre un document.
     *
     * <p>Ce que le navigateur sait afficher s'affiche ({@code inline}) ; le
     * reste se telecharge. Un fichier Word ne se lit pas dans un onglet, et
     * proposer de l'ouvrir la donnerait un ecran vide.</p>
     */
    @GetMapping("/documents/{id}")
    public ResponseEntity<byte[]> ouvrir(@PathVariable Long id) {
        BoardDocument document = documents.require(id);
        ContentDisposition disposition = (document.isLisibleEnLigne()
                ? ContentDisposition.inline()
                : ContentDisposition.attachment())
                .filename(document.getFileName(), StandardCharsets.UTF_8)
                .build();
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(document.getContentType()))
                .header(HttpHeaders.CONTENT_DISPOSITION, disposition.toString())
                // Un PV n'a rien a faire dans le cache d'un poste partage.
                .header(HttpHeaders.CACHE_CONTROL, "private, no-store")
                .body(document.getContent());
    }

    @PostMapping("/documents/{id}/supprimer")
    public String supprimer(@PathVariable Long id,
                            @RequestParam("club") Long clubId,
                            RedirectAttributes redirect) {
        try {
            redirect.addFlashAttribute("info", "« " + documents.supprimer(id) + " » supprimé du dépôt.");
        } catch (ResponseStatusException e) {
            redirect.addFlashAttribute("error", e.getReason());
        }
        return "redirect:/ca?club=" + clubId;
    }

    private Club choisir(List<Club> clubs, Long demande) {
        if (demande != null) {
            for (Club club : clubs) {
                if (demande.equals(club.getId())) {
                    return club;
                }
            }
            throw new ResponseStatusException(org.springframework.http.HttpStatus.FORBIDDEN,
                    "Le depot de ce club ne vous est pas accessible");
        }
        Long actif = currentUser.requirePrincipal().getClubId();
        for (Club club : clubs) {
            if (club.getId().equals(actif)) {
                return club;
            }
        }
        return clubs.get(0);
    }
}
