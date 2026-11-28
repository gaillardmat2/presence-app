package fr.clubsportif.presences.domain;

import jakarta.persistence.Column;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.MappedSuperclass;

import java.time.Instant;
import java.util.Set;

/**
 * Un fichier depose dans l'application : un document du conseil
 * d'administration ({@link BoardDocument}) ou une piece justificative de la
 * comptabilite ({@link CashDocument}).
 *
 * <h2>Ce que fait {@code @MappedSuperclass}</h2>
 * Cette classe n'a pas de table a elle. Ses champs sont des colonnes de la
 * table de chaque classe qui en herite : {@code board_document} et
 * {@code cash_document} ont toutes les deux {@code id}, {@code file_name},
 * {@code content_type}, {@code size_bytes}, {@code content},
 * {@code uploaded_at} et {@code uploaded_by_id}. Les ecrire ici une seule fois
 * ne change rien a la base.
 *
 * <h2>Les methodes statiques</h2>
 * Les listes n'affichent pas l'entite mais un resume sans les octets
 * ({@code BoardDocumentResume}, {@code CashDocumentRepository.Resume}). Les
 * resumes et les entites appellent les memes methodes statiques ci-dessous :
 * la taille et le type d'un fichier se lisent de la meme facon partout.
 */
@MappedSuperclass
public abstract class FichierJoint {

    /** Ce que le navigateur sait afficher sans telecharger. */
    private static final Set<String> LISIBLES = Set.of(
            "application/pdf", "image/png", "image/jpeg", "image/webp", "text/plain");

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** Le nom du fichier tel qu'il a ete envoye. */
    @Column(name = "file_name", nullable = false, length = 200)
    private String fileName;

    @Column(name = "content_type", nullable = false, length = 100)
    private String contentType;

    @Column(name = "size_bytes", nullable = false)
    private long sizeBytes;

    /** Les octets. Sans {@code @Lob}, pour la meme raison que {@link ImageStockee#getData()}. */
    @Column(name = "content", nullable = false)
    private byte[] content;

    @Column(name = "uploaded_at", nullable = false)
    private Instant uploadedAt = Instant.now();

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "uploaded_by_id")
    private Monitor uploadedBy;

    // ------------------------------------------------ lecture d'un fichier

    /** « 812 o », « 248 Ko », « 1,4 Mo » : la taille telle qu'on la lit. */
    public static String tailleLisible(long octets) {
        if (octets < 1024) {
            return octets + " o";
        }
        if (octets < 1024 * 1024) {
            return Math.round(octets / 1024f) + " Ko";
        }
        long dixiemes = Math.round(octets * 10f / (1024 * 1024));
        return (dixiemes / 10) + "," + (dixiemes % 10) + " Mo";
    }

    public static boolean estPdf(String type) {
        return "application/pdf".equalsIgnoreCase(type);
    }

    public static boolean estImage(String type) {
        return type != null && type.toLowerCase().startsWith("image/");
    }

    /** Le navigateur l'ouvre-t-il dans un onglet, ou faut-il le telecharger ? */
    public static boolean estLisibleEnLigne(String type) {
        return type != null && LISIBLES.contains(type.toLowerCase());
    }

    public String getTailleLabel() {
        return tailleLisible(sizeBytes);
    }

    public boolean isPdf() {
        return estPdf(contentType);
    }

    public boolean isImage() {
        return estImage(contentType);
    }

    public boolean isLisibleEnLigne() {
        return estLisibleEnLigne(contentType);
    }

    // ----------------------------------------------------------- accesseurs

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getFileName() {
        return fileName;
    }

    public void setFileName(String fileName) {
        this.fileName = fileName;
    }

    public String getContentType() {
        return contentType;
    }

    public void setContentType(String contentType) {
        this.contentType = contentType;
    }

    public long getSizeBytes() {
        return sizeBytes;
    }

    public void setSizeBytes(long sizeBytes) {
        this.sizeBytes = sizeBytes;
    }

    public byte[] getContent() {
        return content;
    }

    public void setContent(byte[] content) {
        this.content = content;
    }

    public Instant getUploadedAt() {
        return uploadedAt;
    }

    public void setUploadedAt(Instant uploadedAt) {
        this.uploadedAt = uploadedAt;
    }

    public Monitor getUploadedBy() {
        return uploadedBy;
    }

    public void setUploadedBy(Monitor uploadedBy) {
        this.uploadedBy = uploadedBy;
    }
}
