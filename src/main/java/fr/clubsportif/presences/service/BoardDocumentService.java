package fr.clubsportif.presences.service;

import fr.clubsportif.presences.domain.BoardCategory;
import fr.clubsportif.presences.domain.BoardDocument;
import fr.clubsportif.presences.domain.Club;
import fr.clubsportif.presences.domain.Monitor;
import fr.clubsportif.presences.repository.BoardDocumentRepository;
import fr.clubsportif.presences.repository.BoardDocumentResume;
import fr.clubsportif.presences.security.CurrentUser;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;

/**
 * Le depot du conseil d'administration.
 *
 * <h2>Qui voit quoi</h2>
 * Un membre du CA voit le depot des clubs auxquels il appartient ; un
 * administrateur systeme, tous. Le role de gerant n'ouvre rien ici : diriger le
 * logiciel n'est pas sieger au conseil, et les deux listes ne se recouvrent pas
 * dans une ASBL.
 *
 * <h2>Les fichiers vivent en base</h2>
 * Comme les pieces justificatives de la comptabilite. Un lien vers un fichier
 * pose sur l'ordinateur d'un administrateur n'est pas un depot : il disparait
 * avec le mandat de celui qui l'a cree.
 */
@Service
public class BoardDocumentService {

    /** Au-dela, ce n'est plus un PV, c'est une video de gala. */
    public static final long MAX_OCTETS = 15L * 1024 * 1024;

    /**
     * Les types acceptes. Liste fermee : un depot qui accepte tout devient un
     * moyen commode de faire heberger n'importe quoi par le club.
     */
    private static final Set<String> TYPES = Set.of(
            "application/pdf",
            "image/png", "image/jpeg", "image/webp",
            "text/plain", "text/csv",
            "application/msword",
            "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
            "application/vnd.ms-excel",
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
            "application/vnd.ms-powerpoint",
            "application/vnd.openxmlformats-officedocument.presentationml.presentation",
            "application/vnd.oasis.opendocument.text",
            "application/vnd.oasis.opendocument.spreadsheet");

    private final BoardDocumentRepository documents;
    private final ClubService clubService;
    private final CurrentUser currentUser;

    public BoardDocumentService(BoardDocumentRepository documents,
                                ClubService clubService,
                                CurrentUser currentUser) {
        this.documents = documents;
        this.clubService = clubService;
        this.currentUser = currentUser;
    }

    // ---------------------------------------------------------------- acces

    /** Les clubs dont la personne peut ouvrir le depot. */
    @Transactional(readOnly = true)
    public List<Club> clubsVisibles() {
        var principal = currentUser.requirePrincipal();
        if (principal.isSysadmin()) {
            return clubService.allClubs();
        }
        exigerMembreDuCa();
        List<Club> visibles = new java.util.ArrayList<>();
        for (Club club : clubService.allClubs()) {
            if (principal.belongsTo(club.getId())) {
                visibles.add(club);
            }
        }
        return visibles;
    }

    public void exigerAcces(Long clubId) {
        var principal = currentUser.requirePrincipal();
        if (principal.isSysadmin()) {
            return;
        }
        exigerMembreDuCa();
        if (!principal.belongsTo(clubId)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "Le depot de ce club ne vous est pas accessible");
        }
    }

    private void exigerMembreDuCa() {
        if (!currentUser.requirePrincipal().isBoardMember()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "Le depot est reserve aux membres du conseil d'administration");
        }
    }

    // -------------------------------------------------------------- lecture

    @Transactional(readOnly = true)
    public List<BoardDocumentResume> lister(Long clubId) {
        exigerAcces(clubId);
        return documents.resumesDuClub(clubId);
    }

    @Transactional(readOnly = true)
    public BoardDocument require(Long id) {
        BoardDocument document = documents.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Document introuvable"));
        exigerAcces(document.getClub().getId());
        return document;
    }

    // ------------------------------------------------------------- ecriture

    @Transactional
    public BoardDocument deposer(Long clubId, String titre, String categorie, LocalDate date,
                                 String notes, MultipartFile fichier, Monitor auteur) {
        exigerAcces(clubId);
        if (titre == null || titre.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Le document a besoin d'un titre");
        }
        if (fichier == null || fichier.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Aucun fichier n'a ete choisi");
        }
        if (fichier.getSize() > MAX_OCTETS) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Fichier trop lourd : 15 Mo au maximum.");
        }
        String type = fichier.getContentType() == null ? "" : fichier.getContentType().toLowerCase();
        if (!TYPES.contains(type)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Type de fichier refuse. Acceptes : PDF, Word, Excel, PowerPoint, "
                            + "OpenDocument, images et texte.");
        }

        BoardDocument document = new BoardDocument();
        document.setClub(clubService.requireClub(clubId));
        document.setTitle(titre.trim());
        document.setCategory(BoardCategory.parse(categorie));
        document.setDocDate(date);
        document.setNotes(notes == null || notes.isBlank() ? null : notes.trim());
        document.setFileName(nomPropre(fichier.getOriginalFilename()));
        document.setContentType(type);
        document.setSizeBytes(fichier.getSize());
        document.setUploadedBy(auteur);
        try {
            document.setContent(fichier.getBytes());
        } catch (IOException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Fichier illisible");
        }
        return documents.save(document);
    }

    @Transactional
    public String supprimer(Long id) {
        BoardDocument document = require(id);
        String titre = document.getTitle();
        documents.delete(document);
        return titre;
    }

    /**
     * Un nom de fichier sans chemin ni caractere exotique : il repart dans un
     * en-tete HTTP, et ce qui vient du poste de quelqu'un n'y a pas sa place tel
     * quel.
     */
    private String nomPropre(String original) {
        if (original == null || original.isBlank()) {
            return "document";
        }
        String nom = original.replace('\\', '/');
        nom = nom.substring(nom.lastIndexOf('/') + 1);
        nom = nom.replaceAll("[\\p{Cntrl}\"\\r\\n]", "").trim();
        if (nom.length() > 190) {
            nom = nom.substring(nom.length() - 190);
        }
        return nom.isBlank() ? "document" : nom;
    }
}
