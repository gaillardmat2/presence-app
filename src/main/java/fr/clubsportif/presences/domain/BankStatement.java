package fr.clubsportif.presences.domain;

import jakarta.persistence.*;

import java.time.Instant;

/**
 * Un extrait bancaire importe : le depot, pas les lignes.
 *
 * <p>Cette table existe pour qu'un import puisse etre <strong>defait</strong>.
 * Sans elle, un fichier importe deux fois — ou importe dans le mauvais club —
 * se retrouverait fondu dans la masse, et le defaire serait une chasse ligne
 * par ligne. Ici, un import est un objet : on le voit, on le date, on le
 * supprime.</p>
 */
@Entity
@Table(name = "bank_statement")
public class BankStatement {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "club_id", nullable = false)
    private Club club;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private StatementFormat format;

    /**
     * La banque d'ou vient le fichier, telle qu'elle a ete declaree.
     *
     * <p>Retenue sur l'import et non deduite a la lecture : c'est ce qui
     * permettra, le jour ou un profil de colonnes change, de savoir quels
     * extraits ont ete lus avec l'ancien. Les extraits anterieurs a cette
     * colonne ont ete marques ING — tous en venaient.</p>
     */
    @Enumerated(EnumType.STRING)
    @Column(length = 30)
    private Banque bank;

    @Column(name = "file_name", nullable = false, length = 200)
    private String fileName;

    /** Lignes reellement creees. Les doublons ignores n'y sont pas comptes. */
    @Column(name = "line_count", nullable = false)
    private int lineCount;

    /**
     * Depot manuel ou releve automatique. Une ligne suspecte se remonte a son
     * fichier, et un fichier a celui qui l'a mis la.
     */
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private StatementSource source = StatementSource.MANUEL;

    /** L'expediteur du message, pour un extrait venu d'une boite mail. */
    @Column(length = 180)
    private String sender;

    @Column(name = "imported_at", nullable = false)
    private Instant importedAt = Instant.now();

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "imported_by_id")
    private Monitor importedBy;

    // ----------------------------------------------------------- accesseurs

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public Club getClub() {
        return club;
    }

    public void setClub(Club club) {
        this.club = club;
    }

    public StatementFormat getFormat() {
        return format;
    }

    public void setFormat(StatementFormat format) {
        this.format = format;
    }

    public Banque getBank() {
        return bank;
    }

    public void setBank(Banque bank) {
        this.bank = bank;
    }

    public String getFileName() {
        return fileName;
    }

    public void setFileName(String fileName) {
        this.fileName = fileName;
    }

    public int getLineCount() {
        return lineCount;
    }

    public void setLineCount(int lineCount) {
        this.lineCount = lineCount;
    }

    public StatementSource getSource() {
        return source;
    }

    public void setSource(StatementSource source) {
        this.source = source;
    }

    public String getSender() {
        return sender;
    }

    public void setSender(String sender) {
        this.sender = sender;
    }

    public Instant getImportedAt() {
        return importedAt;
    }

    public void setImportedAt(Instant importedAt) {
        this.importedAt = importedAt;
    }

    public Monitor getImportedBy() {
        return importedBy;
    }

    public void setImportedBy(Monitor importedBy) {
        this.importedBy = importedBy;
    }
}
