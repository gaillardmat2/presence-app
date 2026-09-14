package fr.clubsportif.presences.service;

import fr.clubsportif.presences.domain.Monitor;
import fr.clubsportif.presences.domain.MonitorPhoto;
import fr.clubsportif.presences.domain.Student;
import fr.clubsportif.presences.domain.StudentPhoto;
import fr.clubsportif.presences.repository.MonitorPhotoRepository;
import fr.clubsportif.presences.repository.MonitorRepository;
import fr.clubsportif.presences.repository.StudentPhotoRepository;
import fr.clubsportif.presences.repository.StudentRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.time.Instant;
import java.util.Optional;
import java.util.Set;

/**
 * Photos : validation, recadrage et stockage en base, pour les moniteurs comme
 * pour les eleves.
 *
 * Les photos de telephone pesent plusieurs megaoctets alors qu'elles sont
 * affichees dans une pastille de 34 pixels. Elles sont donc systematiquement
 * recadrees au carre et reduites avant stockage : quelques dizaines de
 * kilooctets par moniteur au lieu de plusieurs megaoctets, ce qui compte sur une
 * base hebergee en offre gratuite.
 */
@Service
public class ProfilePhotoService {

    private static final Logger log = LoggerFactory.getLogger(ProfilePhotoService.class);

    /** Cote de l'image stockee, en pixels. Suffisant pour tous les usages actuels. */
    private static final int SIZE = 320;

    /** Taille maximale acceptee en entree. Au-dela, le fichier est refuse avec un message. */
    private static final long MAX_UPLOAD_BYTES = 4L * 1024 * 1024;

    private static final Set<String> ACCEPTED = Set.of("image/jpeg", "image/jpg", "image/png");

    private final MonitorPhotoRepository photoRepository;
    private final MonitorRepository monitorRepository;
    private final StudentPhotoRepository studentPhotoRepository;
    private final StudentRepository studentRepository;

    public ProfilePhotoService(MonitorPhotoRepository photoRepository,
                               MonitorRepository monitorRepository,
                               StudentPhotoRepository studentPhotoRepository,
                               StudentRepository studentRepository) {
        this.photoRepository = photoRepository;
        this.monitorRepository = monitorRepository;
        this.studentPhotoRepository = studentPhotoRepository;
        this.studentRepository = studentRepository;
    }

    /** Erreur de depot presentable a l'utilisateur. */
    public static class InvalidPhotoException extends RuntimeException {
        public InvalidPhotoException(String message) {
            super(message);
        }
    }

    @Transactional(readOnly = true)
    public Optional<MonitorPhoto> find(Long monitorId) {
        return photoRepository.findById(monitorId);
    }

    /**
     * Valide, recadre et enregistre la photo. Met a jour {@code photoUpdatedAt}
     * sur le moniteur, qui sert a la fois d'indicateur de presence et de version
     * dans l'URL.
     */
    @Transactional
    public void store(Monitor monitor, MultipartFile file) {
        byte[] jpeg = lireEtRecadrer(file);

        MonitorPhoto photo = photoRepository.findById(monitor.getId()).orElseGet(MonitorPhoto::new);
        photo.setMonitorId(monitor.getId());
        photo.setContentType("image/jpeg");
        photo.setData(jpeg);
        photo.setUpdatedAt(Instant.now());
        photoRepository.save(photo);

        monitor.setPhotoUpdatedAt(photo.getUpdatedAt());
        monitorRepository.save(monitor);

        log.info("Photo de profil enregistree pour {} ({} ko)", monitor.getEmail(), jpeg.length / 1024);
    }

    @Transactional
    public void delete(Monitor monitor) {
        photoRepository.deleteById(monitor.getId());
        monitor.setPhotoUpdatedAt(null);
        monitorRepository.save(monitor);
        log.info("Photo de profil supprimee pour {}", monitor.getEmail());
    }

    // ------------------------------------------------------------- eleves

    @Transactional(readOnly = true)
    public Optional<StudentPhoto> findStudent(Long studentId) {
        return studentPhotoRepository.findById(studentId);
    }

    /**
     * Meme traitement que pour un moniteur : validation, recadrage carre,
     * reduction, JPEG. Le code de transformation est partage — deux copies
     * auraient fini par diverger sur la taille ou le format.
     */
    @Transactional
    public void store(Student student, MultipartFile file) {
        byte[] jpeg = lireEtRecadrer(file);

        StudentPhoto photo = studentPhotoRepository.findById(student.getId()).orElseGet(StudentPhoto::new);
        photo.setStudentId(student.getId());
        photo.setContentType("image/jpeg");
        photo.setData(jpeg);
        photo.setUpdatedAt(Instant.now());
        studentPhotoRepository.save(photo);

        student.setPhotoUpdatedAt(photo.getUpdatedAt());
        studentRepository.save(student);

        log.info("Photo enregistree pour l'eleve {} ({} ko)", student.getId(), jpeg.length / 1024);
    }

    @Transactional
    public void delete(Student student) {
        studentPhotoRepository.deleteById(student.getId());
        student.setPhotoUpdatedAt(null);
        studentRepository.save(student);
        log.info("Photo supprimee pour l'eleve {}", student.getId());
    }

    // ---------------------------------------------------------- traitement

    /** Validation et recadrage, communs aux deux populations. */
    private byte[] lireEtRecadrer(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new InvalidPhotoException("Aucun fichier n'a ete recu.");
        }
        if (file.getSize() > MAX_UPLOAD_BYTES) {
            throw new InvalidPhotoException("L'image depasse 4 Mo. Choisissez une photo plus legere.");
        }

        String contentType = file.getContentType() == null ? "" : file.getContentType().toLowerCase();
        if (!ACCEPTED.contains(contentType)) {
            throw new InvalidPhotoException("Format non reconnu. Utilisez une image JPEG ou PNG.");
        }

        // Les octets sont lus une fois et gardes : ImageIO en a besoin pour les
        // pixels, et l'etiquette d'orientation se lit dans l'en-tete EXIF, que
        // ImageIO ne rend pas.
        byte[] octets;
        try {
            octets = file.getBytes();
        } catch (IOException ex) {
            throw new InvalidPhotoException("L'image n'a pas pu etre lue.");
        }

        BufferedImage source;
        try (InputStream in = new java.io.ByteArrayInputStream(octets)) {
            source = ImageIO.read(in);
        } catch (IOException ex) {
            throw new InvalidPhotoException("L'image n'a pas pu etre lue.");
        }
        // ImageIO renvoie null sur un fichier dont le contenu n'est pas une image,
        // meme si son type declare est correct.
        if (source == null) {
            throw new InvalidPhotoException("Ce fichier n'est pas une image exploitable.");
        }

        // Redresser AVANT de recadrer, et pas seulement pour que la photo soit
        // droite : le carre se decoupe au centre, et sur une image restee
        // couchee il prenait une bande au milieu du corps au lieu du visage.
        // Voir OrientationExif pour le pourquoi de tout ceci.
        return toSquareJpeg(OrientationExif.redresser(source, octets));
    }

    /**
     * Recadre au carre depuis le centre, reduit a {@value #SIZE} pixels de cote,
     * et encode en JPEG. Le fond est rempli en blanc : une image PNG transparente
     * encodee en JPEG sans cela produirait des zones noires.
     */
    private byte[] toSquareJpeg(BufferedImage source) {
        int side = Math.min(source.getWidth(), source.getHeight());
        int x = (source.getWidth() - side) / 2;
        int y = (source.getHeight() - side) / 2;
        BufferedImage cropped = source.getSubimage(x, y, side, side);

        BufferedImage target = new BufferedImage(SIZE, SIZE, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = target.createGraphics();
        try {
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
            g.setColor(Color.WHITE);
            g.fillRect(0, 0, SIZE, SIZE);
            g.drawImage(cropped, 0, 0, SIZE, SIZE, null);
        } finally {
            g.dispose();
        }

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try {
            ImageIO.write(target, "jpg", out);
        } catch (IOException ex) {
            throw new InvalidPhotoException("L'image n'a pas pu etre convertie.");
        }
        return out.toByteArray();
    }
}
