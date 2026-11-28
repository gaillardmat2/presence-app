package fr.clubsportif.presences.domain;

import jakarta.persistence.*;

import java.time.Instant;

/**
 * Le reglage des colonnes d'un CSV bancaire, pour un club.
 *
 * <h2>Pourquoi un reglage et non un profil par banque</h2>
 * Ecrire dans le code un profil « Belfius », un profil « ING » et ainsi de
 * suite aurait l'air plus simple, et le serait jusqu'au premier changement
 * d'export : personne, cote club, ne pourrait le corriger, et il faudrait une
 * mise en production pour un nom de colonne. Ici le reglage se fait une fois,
 * depuis le fichier reel, par celui qui l'a sous les yeux — et il se refait en
 * deux minutes le jour ou la banque bouge.
 *
 * <h2>Le montant a deux formes</h2>
 * Une colonne signee, ou deux colonnes debit et credit. Les deux existent chez
 * les banques belges ; n'en accepter qu'une reviendrait a refuser la moitie des
 * fichiers.
 */
@Entity
@Table(name = "bank_csv_mapping",
        uniqueConstraints = @UniqueConstraint(name = "uk_bank_csv_mapping_club_banque",
                columnNames = {"club_id", "bank"}))
public class BankCsvMapping {

    /** Colonne non utilisee. */
    public static final int AUCUNE = -1;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /**
     * Un reglage par club <strong>et par banque</strong>.
     *
     * <p>C'etait un reglage par club, et l'association n'en avait qu'une. Le
     * jour ou un club tient deux comptes dans deux banques, ce reglage unique
     * serait juste pour l'une et faux pour l'autre — sans rien pour le dire,
     * puisqu'un CSV mal lu rend des lignes, pas une erreur.</p>
     */
    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "club_id", nullable = false)
    private Club club;

    /** La banque pour laquelle ce reglage a ete pose. */
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private Banque bank = Banque.defaut();

    @Column(length = 60)
    private String label;

    /** Separateur force, ou null pour le laisser detecter. */
    @Column(length = 4)
    private String separator;

    /** Ligne des en-tetes, 1 pour la premiere. Ce qui precede est du preambule. */
    @Column(name = "header_line", nullable = false)
    private int headerLine = 1;

    @Column(name = "col_date", nullable = false)
    private int colDate = AUCUNE;

    @Column(name = "col_amount", nullable = false)
    private int colAmount = AUCUNE;

    @Column(name = "col_debit", nullable = false)
    private int colDebit = AUCUNE;

    @Column(name = "col_credit", nullable = false)
    private int colCredit = AUCUNE;

    @Column(name = "col_counterparty", nullable = false)
    private int colCounterparty = AUCUNE;

    @Column(name = "col_iban", nullable = false)
    private int colIban = AUCUNE;

    @Column(name = "col_communication", nullable = false)
    private int colCommunication = AUCUNE;

    @Column(name = "col_structured", nullable = false)
    private int colStructured = AUCUNE;

    /**
     * La colonne qui alimente « Piece » dans le livre.
     *
     * <p>Le livre attend une reference de justificatif ; la banque n'en a pas.
     * C'est donc au club de designer la colonne qui en tient lieu dans SON
     * export — devise, reference interne, numero d'operation. Laissee vide, la
     * colonne Piece du livre reste a remplir a la main, ce qui est la
     * situation normale d'un mouvement pas encore relu.</p>
     */
    @Column(name = "col_document", nullable = false)
    private int colDocument = AUCUNE;

    /**
     * La seconde colonne de libelle, concatenee a la premiere pour former le
     * libelle du livre. Chez ING : « Details du mouvement ».
     */
    @Column(name = "col_details", nullable = false)
    private int colDetails = AUCUNE;

    @Column(name = "date_format", length = 20)
    private String dateFormat;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt = Instant.now();

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "updated_by_id")
    private Monitor updatedBy;

    /** Un reglage sans date ni montant ne sait rien lire. */
    public boolean isUtilisable() {
        return colDate != AUCUNE && (colAmount != AUCUNE || colDebit != AUCUNE || colCredit != AUCUNE);
    }

    public String getLabelOuDefaut() {
        if (label != null && !label.isBlank()) {
            return label;
        }
        return bank == null ? "Réglage enregistré" : "Réglage " + bank.getLabel();
    }

    public String getBankLabel() {
        return bank == null ? "—" : bank.getLabel();
    }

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

    public Banque getBank() {
        return bank;
    }

    public void setBank(Banque bank) {
        this.bank = bank;
    }

    public String getLabel() {
        return label;
    }

    public void setLabel(String label) {
        this.label = label;
    }

    public String getSeparator() {
        return separator;
    }

    public void setSeparator(String separator) {
        this.separator = separator;
    }

    public int getHeaderLine() {
        return headerLine;
    }

    public void setHeaderLine(int headerLine) {
        this.headerLine = headerLine;
    }

    public int getColDate() {
        return colDate;
    }

    public void setColDate(int colDate) {
        this.colDate = colDate;
    }

    public int getColAmount() {
        return colAmount;
    }

    public void setColAmount(int colAmount) {
        this.colAmount = colAmount;
    }

    public int getColDebit() {
        return colDebit;
    }

    public void setColDebit(int colDebit) {
        this.colDebit = colDebit;
    }

    public int getColCredit() {
        return colCredit;
    }

    public void setColCredit(int colCredit) {
        this.colCredit = colCredit;
    }

    public int getColCounterparty() {
        return colCounterparty;
    }

    public void setColCounterparty(int colCounterparty) {
        this.colCounterparty = colCounterparty;
    }

    public int getColIban() {
        return colIban;
    }

    public void setColIban(int colIban) {
        this.colIban = colIban;
    }

    public int getColCommunication() {
        return colCommunication;
    }

    public void setColCommunication(int colCommunication) {
        this.colCommunication = colCommunication;
    }

    public int getColStructured() {
        return colStructured;
    }

    public void setColStructured(int colStructured) {
        this.colStructured = colStructured;
    }

    public int getColDocument() {
        return colDocument;
    }

    public void setColDocument(int colDocument) {
        this.colDocument = colDocument;
    }

    public int getColDetails() {
        return colDetails;
    }

    public void setColDetails(int colDetails) {
        this.colDetails = colDetails;
    }

    public String getDateFormat() {
        return dateFormat;
    }

    public void setDateFormat(String dateFormat) {
        this.dateFormat = dateFormat;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(Instant updatedAt) {
        this.updatedAt = updatedAt;
    }

    public Monitor getUpdatedBy() {
        return updatedBy;
    }

    public void setUpdatedBy(Monitor updatedBy) {
        this.updatedBy = updatedBy;
    }
}
