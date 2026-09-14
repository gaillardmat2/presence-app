package fr.clubsportif.presences.service;

import fr.clubsportif.presences.domain.CashDocument;
import fr.clubsportif.presences.domain.CashEntry;
import fr.clubsportif.presences.domain.Monitor;
import fr.clubsportif.presences.repository.CashDocumentRepository;
import fr.clubsportif.presences.security.AccessGuard;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.MemoryCacheImageOutputStream;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Les pieces justificatives : validation, reduction des photos, stockage.
 *
 * <h2>Une photo de facture n'est pas une photo de profil</h2>
 * {@link ProfilePhotoService} recadre au carre et reduit a 320 pixels : parfait
 * pour une pastille, ruineux pour une facture, dont on doit pouvoir relire le
 * montant. Ici l'image est reduite <strong>sans recadrage</strong>, a 1600
 * pixels sur son plus grand cote — assez pour lire un ticket photographie de
 * pres, assez peu pour qu'une photo de telephone de six megaoctets en pese
 * quelques centaines de kilooctets. La base gratuite tient un gigaoctet ; une
 * annee de pieces non reduites la remplirait a elle seule.
 *
 * <h2>Les PDF passent intacts</h2>
 * Un PDF de facture pese quelques dizaines de kilooctets et contient du texte.
 * Le recompresser ne gagnerait rien et perdrait ce texte — celui-la meme que la
 * lecture automatique ira chercher.
 */
@Service
public class CashDocumentService {

    private static final Logger log = LoggerFactory.getLogger(CashDocumentService.class);

    /** Plus grand cote d'une image stockee, en pixels. */
    private static final int MAX_COTE = 1600;

    /** Qualite JPEG. Au-dessus, le gain de lisibilite ne paie plus les octets. */
    private static final float QUALITE = 0.75f;

    /** Taille maximale acceptee en entree, avant reduction. */
    private static final long MAX_UPLOAD_BYTES = 8L * 1024 * 1024;

    /** Taille maximale d'un PDF conserve tel quel. */
    private static final long MAX_PDF_BYTES = 4L * 1024 * 1024;

    private static final Set<String> IMAGES = Set.of("image/jpeg", "image/jpg", "image/png", "image/heic");
    private static final String PDF = "application/pdf";

    private final CashDocumentRepository repository;
    private final AccessGuard guard;

    public CashDocumentService(CashDocumentRepository repository, AccessGuard guard) {
        this.repository = repository;
        this.guard = guard;
    }

    /** Refus presentable a l'utilisateur : il dit quoi faire, pas ce qui a plante. */
    public static class InvalidDocumentException extends RuntimeException {
        public InvalidDocumentException(String message) {
            super(message);
        }
    }

    // -------------------------------------------------------------- lecture

    @Transactional(readOnly = true)
    public List<CashDocumentRepository.Resume> of(Long entryId) {
        return repository.findByEntryIdOrderByUploadedAtAscIdAsc(entryId);
    }

    /** Les mouvements d'un exercice qui portent au moins une piece. */
    @Transactional(readOnly = true)
    public List<Long> avecPiece(Long clubId, int annee) {
        return repository.entryIdsWithDocument(clubId,
                java.time.LocalDate.of(annee, 1, 1), java.time.LocalDate.of(annee, 12, 31));
    }

    /**
     * Une piece et ses octets, apres verification que le club de son mouvement
     * est accessible. La garde est ici et non dans le controleur : c'est la
     * seule porte vers les octets, et une porte se ferme la ou elle est.
     */
    @Transactional(readOnly = true)
    public CashDocument require(Long id) {
        CashDocument document = repository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Piece introuvable"));
        guard.requireClubAccess(document.getEntry().getClub().getId());
        return document;
    }

    // ------------------------------------------------------------- ecriture

    /**
     * Attache une piece deja lue a un mouvement.
     *
     * <p>Le contenu arrive <strong>deja valide</strong>, par {@link #lire}. La
     * separation est deliberee : la validation doit avoir lieu <em>avant</em>
     * l'ecriture du mouvement, sinon un fichier refuse laisserait une ligne
     * inscrite au livre et une piece manquante — l'utilisateur croyant avoir
     * tout enregistre. Ici, on ne fait plus qu'ecrire.</p>
     */
    @Transactional
    public CashDocument attacher(CashEntry entry, Contenu contenu, String nomOrigine, Monitor auteur) {
        if (contenu == null) {
            return null;
        }

        CashDocument document = new CashDocument();
        document.setEntry(entry);
        document.setFileName(nomPropre(nomOrigine, contenu.contentType()));
        document.setContentType(contenu.contentType());
        document.setContent(contenu.octets());
        document.setSizeBytes(contenu.octets().length);
        document.setUploadedAt(Instant.now());
        document.setUploadedBy(auteur);
        repository.save(document);

        log.info("Piece justificative attachee au mouvement {} : {} ({} ko)",
                entry.getId(), document.getFileName(), document.getSizeBytes() / 1024);
        return document;
    }

    @Transactional
    public void supprimer(Long id) {
        CashDocument document = require(id);
        repository.delete(document);
        log.info("Piece justificative {} supprimee du mouvement {}", id, document.getEntry().getId());
    }

    // ---------------------------------------------------------- traitement

    /** Ce qui sera stocke : le type retenu et les octets, apres reduction. */
    public record Contenu(String contentType, byte[] octets) {
    }

    /**
     * Valide le depot et rend les octets a stocker, ou {@code null} si aucun
     * fichier n'a ete envoye — le cas ordinaire d'un formulaire dont le champ
     * n'a pas ete rempli, qui n'est pas une erreur.
     *
     * <p>Publique : la lecture automatique d'une piece passera par le meme
     * controle, et deux validations differentes du meme fichier finiraient par
     * se contredire.</p>
     */
    public Contenu lire(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            return null;
        }
        if (file.getSize() > MAX_UPLOAD_BYTES) {
            throw new InvalidDocumentException(
                    "Le fichier depasse 8 Mo. Photographiez la piece de moins pres, ou envoyez le PDF.");
        }

        String type = file.getContentType() == null
                ? "" : file.getContentType().toLowerCase(Locale.ROOT).trim();

        if (PDF.equals(type)) {
            if (file.getSize() > MAX_PDF_BYTES) {
                throw new InvalidDocumentException("Ce PDF depasse 4 Mo. Envoyez-en une version allegee.");
            }
            return new Contenu(PDF, octets(file));
        }

        if (!IMAGES.contains(type)) {
            throw new InvalidDocumentException(
                    "Format non reconnu. Joignez un PDF, ou une photo au format JPEG ou PNG.");
        }

        // Lus une fois : les pixels pour ImageIO, l'en-tete EXIF pour savoir
        // dans quel sens l'appareil tenait. Une piece justificative photographiee
        // en portrait arrivait couchee, et une facture couchee ne se lit pas.
        byte[] octets = octets(file);

        BufferedImage source;
        try (InputStream in = new java.io.ByteArrayInputStream(octets)) {
            source = ImageIO.read(in);
        } catch (IOException ex) {
            throw new InvalidDocumentException("L'image n'a pas pu etre lue.");
        }
        // ImageIO rend null sur un fichier dont le contenu n'est pas une image,
        // meme quand son type declare est correct. C'est aussi le cas du HEIC
        // d'un iPhone, que le JDK ne sait pas decoder : le message doit donc
        // dire quoi faire, et non constater un echec.
        if (source == null) {
            throw new InvalidDocumentException(
                    "Cette image n'a pas pu etre decodee. Sur iPhone, reglez l'appareil photo sur "
                            + "« Le plus compatible », ou envoyez la piece en PDF.");
        }
        return new Contenu("image/jpeg", reduire(OrientationExif.redresser(source, octets)));
    }

    private byte[] octets(MultipartFile file) {
        try {
            return file.getBytes();
        } catch (IOException ex) {
            throw new InvalidDocumentException("Le fichier n'a pas pu etre lu.");
        }
    }

    /**
     * Reduit sans recadrer : une facture perd son montant si on lui coupe un
     * bord. L'image plus petite que la limite est quand meme reencodee en
     * JPEG — un PNG d'appareil photo pese souvent dix fois son equivalent.
     */
    private byte[] reduire(BufferedImage source) {
        int largeur = source.getWidth();
        int hauteur = source.getHeight();
        double facteur = Math.min(1.0, (double) MAX_COTE / Math.max(largeur, hauteur));

        int cible_l = Math.max(1, (int) Math.round(largeur * facteur));
        int cible_h = Math.max(1, (int) Math.round(hauteur * facteur));

        BufferedImage sortie = new BufferedImage(cible_l, cible_h, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = sortie.createGraphics();
        // Le fond est rempli en blanc avant le dessin : sans cela, les zones
        // transparentes d'un PNG ressortiraient en noir apres encodage JPEG.
        g.setColor(Color.WHITE);
        g.fillRect(0, 0, cible_l, cible_h);
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
        g.drawImage(source, 0, 0, cible_l, cible_h, null);
        g.dispose();

        return enJpeg(sortie);
    }

    private byte[] enJpeg(BufferedImage image) {
        ImageWriter writer = ImageIO.getImageWritersByFormatName("jpeg").next();
        ByteArrayOutputStream sortie = new ByteArrayOutputStream();
        try (MemoryCacheImageOutputStream flux = new MemoryCacheImageOutputStream(sortie)) {
            writer.setOutput(flux);
            ImageWriteParam parametres = writer.getDefaultWriteParam();
            parametres.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
            parametres.setCompressionQuality(QUALITE);
            writer.write(null, new IIOImage(image, null, null), parametres);
            flux.flush();
        } catch (IOException ex) {
            throw new InvalidDocumentException("L'image n'a pas pu etre enregistree.");
        } finally {
            writer.dispose();
        }
        return sortie.toByteArray();
    }

    /**
     * Le nom d'origine, nettoye. Un nom vient du poste de la personne : il peut
     * contenir un chemin, des caracteres de controle, ou faire trois cents
     * caracteres. On garde ce qui aide a reconnaitre la piece.
     */
    private String nomPropre(String original, String contentType) {
        String nom = original == null ? "" : original.trim();
        int barre = Math.max(nom.lastIndexOf('/'), nom.lastIndexOf('\\'));
        if (barre >= 0) {
            nom = nom.substring(barre + 1);
        }
        nom = nom.replaceAll("[\\p{Cntrl}]", "").trim();
        if (nom.isEmpty()) {
            nom = PDF.equals(contentType) ? "piece.pdf" : "piece.jpg";
        }
        if (nom.length() > 200) {
            nom = nom.substring(0, 200);
        }
        return nom;
    }
}
