package fr.clubsportif.presences.domain;

import jakarta.persistence.*;

import java.time.Instant;

/**
 * Une piece justificative : la facture, le ticket, l'extrait qui prouve un
 * mouvement.
 *
 * <h2>Les octets sont ici, pas sur le mouvement</h2>
 * {@link CashEntry} est lue en liste — tout un exercice d'un coup, sur l'ecran
 * du livre. Une colonne binaire sur cette entite ferait transiter toutes les
 * factures de l'annee a chaque affichage du livre. Ici, les octets ne sont lus
 * que par la route qui les sert. C'est la meme decision que pour
 * {@link MonitorPhoto}, prise pour la meme raison.
 *
 * <h2>Sans @Lob, deliberement</h2>
 * Sur PostgreSQL, Hibernate traduit un {@code @Lob byte[]} en {@code oid} :
 * un large object stocke hors de la table, qui survit a la suppression de sa
 * ligne et demande un nettoyage explicite. Un {@code byte[]} nu se mappe en
 * {@code bytea}, ce que cree la migration. Reintroduire {@code @Lob} ferait
 * echouer la validation du schema au demarrage.
 */
@Entity
@Table(name = "cash_document")
public class CashDocument {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "entry_id", nullable = false)
    private CashEntry entry;

    @Column(name = "file_name", nullable = false, length = 200)
    private String fileName;

    @Column(name = "content_type", nullable = false, length = 100)
    private String contentType;

    @Column(name = "size_bytes", nullable = false)
    private long sizeBytes;

    @Column(name = "content", nullable = false)
    private byte[] content;

    @Column(name = "uploaded_at", nullable = false)
    private Instant uploadedAt = Instant.now();

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "uploaded_by_id")
    private Monitor uploadedBy;

    public boolean isPdf() {
        return "application/pdf".equalsIgnoreCase(contentType);
    }

    /** Une image s'affiche dans la page ; un PDF s'ouvre a cote. */
    public boolean isImage() {
        return contentType != null && contentType.toLowerCase().startsWith("image/");
    }

    /** « 248 ko », « 1,4 Mo » — la taille telle qu'on la lit, pas en octets. */
    public String getSizeLabel() {
        if (sizeBytes < 1024) {
            return sizeBytes + " o";
        }
        if (sizeBytes < 1024 * 1024) {
            return (sizeBytes / 1024) + " ko";
        }
        long dixiemes = (sizeBytes * 10) / (1024 * 1024);
        return (dixiemes / 10) + "," + (dixiemes % 10) + " Mo";
    }

    // ----------------------------------------------------------- accesseurs

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public CashEntry getEntry() {
        return entry;
    }

    public void setEntry(CashEntry entry) {
        this.entry = entry;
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
