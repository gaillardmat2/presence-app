package fr.clubsportif.presences.service;

import fr.clubsportif.presences.domain.ClubSignature;
import fr.clubsportif.presences.repository.ClubSignatureRepository;
import fr.clubsportif.presences.security.AccessGuard;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import javax.imageio.ImageIO;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.time.Instant;
import java.util.Optional;

/**
 * La signature du club : depot, remplacement, et preparation pour le classeur
 * de volontariat.
 *
 * <h2>Qui peut la changer</h2>
 * L'administrateur systeme, et le gerant du club — pour son club seulement.
 * Le controle est ici, pas seulement dans le menu : {@link AccessGuard}
 * refuse un moniteur, et un gerant qui posterait l'identifiant d'un autre
 * club.
 *
 * <h2>En base, pas sur le disque</h2>
 * Le disque d'un hebergement gratuit disparait a chaque redeploiement. Les
 * octets suivent donc le club, comme les photos et les pieces justificatives.
 *
 * <h2>Ce qui est stocke</h2>
 * PNG, JPEG ou WebP a l'entree. On ne garde qu'un PNG : Excel n'embarque pas
 * le WebP, et un seul format evite de deviner a l'export. Les marges blanches
 * sont rognees pour que le trait, et non la page autour, tienne dans le bloc
 * de signature. L'apercu d'administration montre ce PNG : c'est exactement
 * l'image qui partira dans le classeur.
 */
@Service
public class ClubSignatureService {

    private static final Logger log = LoggerFactory.getLogger(ClubSignatureService.class);

    /** Au-dela, ce n'est plus une signature, c'est une photo de salle. */
    private static final long MAX_OCTETS = 4L * 1024 * 1024;

    /** Cote max stocke, en pixels. Largement assez pour 7 cm a l'impression. */
    private static final int COTE_MAX = 1600;

    private final ClubSignatureRepository signatures;
    private final AccessGuard guard;

    public ClubSignatureService(ClubSignatureRepository signatures, AccessGuard guard) {
        this.signatures = signatures;
        this.guard = guard;
    }

    /**
     * L'image telle que le classeur la pose. {@code null} s'il n'y en a pas,
     * ou si les octets en base ne se relisent plus : l'export continue, sans
     * image cassee.
     */
    public record ImageClasseur(byte[] png, int largeurPx, int hauteurPx) {
    }

    @Transactional(readOnly = true)
    public Optional<ClubSignature> trouver(Long clubId) {
        return signatures.findByClubId(clubId);
    }

    /**
     * Ce que la convention embarque. Pas de controle d'acces ici : l'appelant
     * a deja restreint les clubs dont il a le droit d'exporter les heures.
     */
    @Transactional(readOnly = true)
    public ImageClasseur pourExcel(Long clubId) {
        ClubSignature signature = signatures.findByClubId(clubId).orElse(null);
        if (signature == null || signature.getData() == null || signature.getData().length == 0) {
            return null;
        }
        try {
            BufferedImage image = ImageIO.read(new ByteArrayInputStream(signature.getData()));
            if (image == null || image.getWidth() <= 0 || image.getHeight() <= 0) {
                log.warn("Signature du club {} illisible : l'export partira sans elle", clubId);
                return null;
            }
            return new ImageClasseur(signature.getData(), image.getWidth(), image.getHeight());
        } catch (IOException e) {
            log.warn("Signature du club {} illisible : l'export partira sans elle", clubId);
            return null;
        }
    }

    @Transactional
    public void enregistrer(Long clubId, MultipartFile fichier) {
        guard.requireClubAccess(clubId);
        byte[] png = normaliser(fichier);

        ClubSignature signature = signatures.findByClubId(clubId).orElseGet(ClubSignature::new);
        signature.setClubId(clubId);
        signature.setContentType("image/png");
        signature.setData(png);
        signature.setUpdatedAt(Instant.now());
        signatures.save(signature);
        log.info("Signature enregistree pour le club {} ({} ko)", clubId, png.length / 1024);
    }

    @Transactional
    public void retirer(Long clubId) {
        guard.requireClubAccess(clubId);
        if (signatures.existsByClubId(clubId)) {
            signatures.deleteByClubId(clubId);
            log.info("Signature retiree pour le club {}", clubId);
        }
    }

    // ------------------------------------------------------------- lecture

    private byte[] normaliser(MultipartFile fichier) {
        if (fichier == null || fichier.isEmpty()) {
            throw refus("Aucun fichier n'a été choisi.");
        }
        if (fichier.getSize() > MAX_OCTETS) {
            throw refus("L'image dépasse 4 Mo.");
        }

        byte[] octets;
        try {
            octets = fichier.getBytes();
        } catch (IOException e) {
            throw refus("L'image n'a pas pu être lue.");
        }
        String format = format(octets);
        if (format == null) {
            throw refus("Format non reconnu. Utilisez un PNG, un JPEG ou un WebP.");
        }

        BufferedImage image;
        try (ByteArrayInputStream in = new ByteArrayInputStream(octets)) {
            image = ImageIO.read(in);
        } catch (IOException | UnsatisfiedLinkError | NoClassDefFoundError e) {
            image = null;
        }
        if (image == null) {
            if ("webp".equals(format)) {
                throw refus("Ce WebP n'a pas pu être lu. Enregistrez la signature en PNG ou JPEG.");
            }
            throw refus("Ce fichier n'est pas une image exploitable.");
        }
        if (image.getWidth() > 8000 || image.getHeight() > 8000) {
            throw refus("L'image est trop grande. 8 000 pixels de côté au maximum.");
        }

        BufferedImage prete = rogner(reduire(image));
        return enPng(prete);
    }

    /**
     * PNG, JPEG ou WebP, reconnus a leurs octets et non au nom du fichier :
     * une extension se renomme, un en-tete non.
     */
    static String format(byte[] data) {
        if (data == null) {
            return null;
        }
        if (data.length >= 8
                && (data[0] & 0xFF) == 0x89
                && data[1] == 0x50
                && data[2] == 0x4E
                && data[3] == 0x47) {
            return "png";
        }
        if (data.length >= 3
                && (data[0] & 0xFF) == 0xFF
                && (data[1] & 0xFF) == 0xD8
                && (data[2] & 0xFF) == 0xFF) {
            return "jpeg";
        }
        if (data.length >= 12
                && data[0] == 'R' && data[1] == 'I' && data[2] == 'F' && data[3] == 'F'
                && data[8] == 'W' && data[9] == 'E' && data[10] == 'B' && data[11] == 'P') {
            return "webp";
        }
        return null;
    }

    /** Ramene le plus grand cote a {@value #COTE_MAX}. Une petite image n'est pas agrandie. */
    private static BufferedImage reduire(BufferedImage source) {
        int w = source.getWidth();
        int h = source.getHeight();
        if (w <= COTE_MAX && h <= COTE_MAX) {
            return source;
        }
        double echelle = Math.min((double) COTE_MAX / w, (double) COTE_MAX / h);
        int nw = Math.max(1, (int) Math.round(w * echelle));
        int nh = Math.max(1, (int) Math.round(h * echelle));
        BufferedImage dest = new BufferedImage(nw, nh, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = dest.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g.drawImage(source, 0, 0, nw, nh, null);
        g.dispose();
        return dest;
    }

    /**
     * Retire le blanc autour du trait. Une signature photographiee au milieu
     * d'une page blanche, posee telle quelle, tiendrait dans un timbre.
     */
    private static BufferedImage rogner(BufferedImage source) {
        int w = source.getWidth();
        int h = source.getHeight();
        int minX = w;
        int minY = h;
        int maxX = -1;
        int maxY = -1;
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                if (encre(source.getRGB(x, y))) {
                    if (x < minX) {
                        minX = x;
                    }
                    if (y < minY) {
                        minY = y;
                    }
                    if (x > maxX) {
                        maxX = x;
                    }
                    if (y > maxY) {
                        maxY = y;
                    }
                }
            }
        }
        if (maxX < 0) {
            return source;
        }
        int pad = 8;
        minX = Math.max(0, minX - pad);
        minY = Math.max(0, minY - pad);
        maxX = Math.min(w - 1, maxX + pad);
        maxY = Math.min(h - 1, maxY + pad);
        return source.getSubimage(minX, minY, maxX - minX + 1, maxY - minY + 1);
    }

    /** Un pixel transparent ou presque blanc n'est pas le trait. */
    private static boolean encre(int argb) {
        int alpha = (argb >>> 24) & 0xFF;
        if (alpha < 16) {
            return false;
        }
        int r = (argb >>> 16) & 0xFF;
        int g = (argb >>> 8) & 0xFF;
        int b = argb & 0xFF;
        return r < 245 || g < 245 || b < 245;
    }

    private static byte[] enPng(BufferedImage source) {
        BufferedImage argb = new BufferedImage(
                source.getWidth(), source.getHeight(), BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = argb.createGraphics();
        g.drawImage(source, 0, 0, null);
        g.dispose();
        ByteArrayOutputStream sortie = new ByteArrayOutputStream();
        try {
            if (!ImageIO.write(argb, "png", sortie)) {
                throw refus("L'image n'a pas pu être enregistrée.");
            }
        } catch (IOException e) {
            throw refus("L'image n'a pas pu être enregistrée.");
        }
        return sortie.toByteArray();
    }

    private static ResponseStatusException refus(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }
}
