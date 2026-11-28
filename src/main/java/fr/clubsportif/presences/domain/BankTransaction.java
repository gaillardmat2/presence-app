package fr.clubsportif.presences.domain;

import jakarta.persistence.*;

import java.time.Instant;
import java.time.LocalDate;

/**
 * Une ligne d'extrait bancaire.
 *
 * <h2>Le montant est signe, contrairement au livre</h2>
 * Dans le livre, le sens est une colonne et le montant reste positif : c'est la
 * personne qui declare une recette ou une depense. Ici la source est la banque,
 * qui parle en debit et credit. Traduire vers le modele du livre a l'import
 * ferait une occasion de plus de se tromper, sur des donnees qu'on ne saisit
 * pas et qu'on ne peut donc pas relire.
 */
@Entity
@Table(name = "bank_transaction")
public class BankTransaction {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "club_id", nullable = false)
    private Club club;

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "statement_id", nullable = false)
    private BankStatement statement;

    @Column(name = "value_date", nullable = false)
    private LocalDate valueDate;

    /** En centimes, signe : positif quand l'argent entre. */
    @Column(name = "amount_cents", nullable = false)
    private long amountCents;

    @Column(name = "counterparty_name", length = 140)
    private String counterpartyName;

    @Column(name = "counterparty_iban", length = 40)
    private String counterpartyIban;

    @Column(length = 300)
    private String communication;

    /**
     * Le recit de l'operation, seconde colonne chez les banques qui en ont une.
     * Chez ING, « Details du mouvement » : c'est la que vit la phrase utile
     * quand la colonne « Libelles » se contente d'un intitule.
     */
    @Column(length = 600)
    private String details;

    @Column(name = "structured_reference", length = 30)
    private String structuredReference;

    /**
     * La reference de piece lue dans le fichier, quand une colonne la porte.
     *
     * <p>Retenue ici, et pas seulement recopiee dans le livre, pour que le
     * rattrapage « inscrire au livre » d'un extrait deja importe la retrouve.
     * Sinon elle n'existerait que le temps de l'import, et les extraits
     * anterieurs repartiraient sans piece.</p>
     */
    @Column(name = "document_ref", length = 80)
    private String documentRef;

    /** Empreinte de la ligne : c'est elle qui empeche un double import. */
    @Column(name = "external_ref", nullable = false, length = 120)
    private String externalRef;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "matched_entry_id")
    private CashEntry matchedEntry;

    @Column(name = "matched_at")
    private Instant matchedAt;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "matched_by_id")
    private Monitor matchedBy;

    public boolean isCredit() {
        return amountCents >= 0;
    }

    /** Le montant tel qu'on le lit, sans signe : la colonne dit deja le sens. */
    public String getAmountLabel() {
        return CashEntry.format(Math.abs(amountCents));
    }

    public boolean isMatched() {
        return matchedEntry != null;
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

    public BankStatement getStatement() {
        return statement;
    }

    public void setStatement(BankStatement statement) {
        this.statement = statement;
    }

    public LocalDate getValueDate() {
        return valueDate;
    }

    public void setValueDate(LocalDate valueDate) {
        this.valueDate = valueDate;
    }

    public long getAmountCents() {
        return amountCents;
    }

    public void setAmountCents(long amountCents) {
        this.amountCents = amountCents;
    }

    public String getCounterpartyName() {
        return counterpartyName;
    }

    public void setCounterpartyName(String counterpartyName) {
        this.counterpartyName = counterpartyName;
    }

    public String getCounterpartyIban() {
        return counterpartyIban;
    }

    public void setCounterpartyIban(String counterpartyIban) {
        this.counterpartyIban = counterpartyIban;
    }

    public String getCommunication() {
        return communication;
    }

    public void setCommunication(String communication) {
        this.communication = communication;
    }

    public String getDetails() {
        return details;
    }

    public void setDetails(String details) {
        this.details = details;
    }

    public String getStructuredReference() {
        return structuredReference;
    }

    public void setStructuredReference(String structuredReference) {
        this.structuredReference = structuredReference;
    }

    public String getDocumentRef() {
        return documentRef;
    }

    public void setDocumentRef(String documentRef) {
        this.documentRef = documentRef;
    }

    public String getExternalRef() {
        return externalRef;
    }

    public void setExternalRef(String externalRef) {
        this.externalRef = externalRef;
    }

    public CashEntry getMatchedEntry() {
        return matchedEntry;
    }

    public void setMatchedEntry(CashEntry matchedEntry) {
        this.matchedEntry = matchedEntry;
    }

    public Instant getMatchedAt() {
        return matchedAt;
    }

    public void setMatchedAt(Instant matchedAt) {
        this.matchedAt = matchedAt;
    }

    public Monitor getMatchedBy() {
        return matchedBy;
    }

    public void setMatchedBy(Monitor matchedBy) {
        this.matchedBy = matchedBy;
    }
}
