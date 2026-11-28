package fr.clubsportif.presences.domain;

import jakarta.persistence.*;

import java.time.Instant;
import java.time.LocalDate;

/**
 * Une ligne du livre des recettes et depenses.
 *
 * <h2>Ce n'est pas de la partie double</h2>
 * Une petite ASBL tient un livre, pas des comptes : chaque ligne est une entree
 * ou une sortie d'argent, datee, classee dans une rubrique du modele legal, et
 * justifiee par une piece. Il n'y a ni contrepartie ni balance a equilibrer.
 * Vouloir y mettre de la partie double compliquerait la saisie sans rien
 * apporter a l'etat annuel, qui ne demande que ces colonnes.
 *
 * <h2>Les montants sont des entiers</h2>
 * En centimes. Un montant en virgule flottante finit toujours par afficher
 * 12,299999 dans un total, et une comptabilite qui ne tombe pas juste n'est pas
 * une comptabilite. Le signe, lui, n'est pas dans le montant mais dans
 * {@link #direction} : un nombre negatif dans un livre est une faute de saisie
 * qui ne se voit qu'a la totalisation.
 */
@Entity
@Table(name = "cash_entry")
public class CashEntry {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "club_id", nullable = false)
    private Club club;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private CashDirection direction;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 40)
    private CashCategory category;

    @Column(name = "entry_date", nullable = false)
    private LocalDate entryDate;

    @Column(nullable = false, length = 200)
    private String label;

    @Column(name = "amount_cents", nullable = false)
    private long amountCents;

    @Enumerated(EnumType.STRING)
    @Column(name = "payment_method", nullable = false, length = 10)
    private PaymentMethod paymentMethod = PaymentMethod.BANQUE;

    @Column(name = "document_ref", length = 80)
    private String documentRef;

    /**
     * La ligne du plan comptable choisie dans la liste, telle quelle.
     *
     * <p>Elle n'etait retenue nulle part : la liste posait la rubrique et le
     * libelle puis s'oubliait, et rouvrir la fiche la montrait revenue a
     * « — aucune — ». On voyait donc un choix disparaitre apres l'avoir
     * enregistre, ce qui laisse penser que l'enregistrement lui-meme n'a pas
     * marche.</p>
     *
     * <p>Elle double en partie le libelle, et c'est voulu : le libelle reste
     * libre — on le precise, on y ajoute un nom — tandis que celle-ci dit sous
     * quelle ligne du plan le mouvement a ete range. C'est elle qui permettra
     * de regrouper proprement, meme quand le libelle a ete enrichi.</p>
     */
    @Column(name = "plan_line", length = 160)
    private String planLine;

    @Column(length = 500)
    private String notes;

    /**
     * La communication structuree belge, telle qu'elle est lue sur la piece.
     * Stockee sans normalisation : c'est le rapprochement bancaire qui
     * comparera, et il saura ignorer les separateurs.
     */
    @Column(name = "structured_reference", length = 30)
    private String structuredReference;

    /** L'IBAN d'en face : le fournisseur sur une facture, le membre sur un versement. */
    @Column(name = "counterparty_iban", length = 40)
    private String counterpartyIban;

    /**
     * Le nom d'en face. Le libelle raconte ce qui a ete achete ; celui-ci nomme
     * QUI — et c'est ce que l'extrait bancaire donnera de son cote.
     */
    @Column(name = "counterparty_name", length = 120)
    private String counterpartyName;

    /**
     * Inscrit automatiquement depuis un extrait, et pas encore relu.
     *
     * <p>La banque donne la date, le montant et la contrepartie. Elle ne donne
     * ni la rubrique du modele legal, ni un libelle lisible, ni la piece — les
     * trois choses qui font le livre. Ce drapeau dit « il manque le jugement
     * humain » et retombe des que quelqu'un enregistre la fiche.</p>
     */
    @Column(name = "to_classify", nullable = false)
    private boolean toClassify = false;

    /**
     * Le membre dont cette ligne est la cotisation, quand c'en est une.
     *
     * <p>Une cotisation versee <em>est</em> une recette du livre : lui donner sa
     * propre table aurait cree une seconde verite, et la question de savoir
     * pourquoi les deux ne tombent pas pareil. Deux colonnes suffisent — de qui,
     * et pour quelle saison.</p>
     *
     * <p>C'est la <strong>personne</strong> et non l'eleve : un membre change de
     * groupe, quitte le club, revient ; son identite, elle, ne bouge pas. Une
     * cotisation rattachee a une fiche d'eleve se perdrait au premier
     * changement de groupe.</p>
     */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "person_id")
    private Person person;

    /**
     * La saison payee, par son annee de depart : 2025 vaut 2025-2026.
     *
     * <p>Distincte de l'exercice, qui se lit sur {@link #entryDate} : un
     * versement de septembre 2025 est une recette de l'exercice 2025 et une
     * cotisation de la saison 2025-2026. Le greffe compte en annee civile, le
     * club en saisons ; aucun des deux n'a tort.</p>
     */
    @Column(name = "fee_season")
    private Integer feeSeason;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "created_by_id")
    private Monitor createdBy;

    /** « 125,00 » — le format belge, virgule comprise. */
    public String getAmountLabel() {
        return format(amountCents);
    }

    /** Le montant tel qu'il pese dans un solde : positif en recette, negatif en depense. */
    public long getSignedCents() {
        return direction == CashDirection.DEPENSE ? -amountCents : amountCents;
    }

    public static String format(long cents) {
        long absolu = Math.abs(cents);
        String texte = (absolu / 100) + "," + String.format("%02d", absolu % 100);
        return cents < 0 ? "-" + texte : texte;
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

    public CashDirection getDirection() {
        return direction;
    }

    public void setDirection(CashDirection direction) {
        this.direction = direction;
    }

    public CashCategory getCategory() {
        return category;
    }

    public void setCategory(CashCategory category) {
        this.category = category;
    }

    public LocalDate getEntryDate() {
        return entryDate;
    }

    public void setEntryDate(LocalDate entryDate) {
        this.entryDate = entryDate;
    }

    public String getLabel() {
        return label;
    }

    public void setLabel(String label) {
        this.label = label;
    }

    public long getAmountCents() {
        return amountCents;
    }

    public void setAmountCents(long amountCents) {
        this.amountCents = amountCents;
    }

    public PaymentMethod getPaymentMethod() {
        return paymentMethod;
    }

    public void setPaymentMethod(PaymentMethod paymentMethod) {
        this.paymentMethod = paymentMethod;
    }

    public String getDocumentRef() {
        return documentRef;
    }

    public void setDocumentRef(String documentRef) {
        this.documentRef = documentRef;
    }

    public String getPlanLine() {
        return planLine;
    }

    public void setPlanLine(String planLine) {
        this.planLine = planLine;
    }

    public String getNotes() {
        return notes;
    }

    public void setNotes(String notes) {
        this.notes = notes;
    }

    public String getStructuredReference() {
        return structuredReference;
    }

    public void setStructuredReference(String structuredReference) {
        this.structuredReference = structuredReference;
    }

    public String getCounterpartyIban() {
        return counterpartyIban;
    }

    public void setCounterpartyIban(String counterpartyIban) {
        this.counterpartyIban = counterpartyIban;
    }

    public String getCounterpartyName() {
        return counterpartyName;
    }

    public void setCounterpartyName(String counterpartyName) {
        this.counterpartyName = counterpartyName;
    }

    public boolean isToClassify() {
        return toClassify;
    }

    public void setToClassify(boolean toClassify) {
        this.toClassify = toClassify;
    }

    public Person getPerson() {
        return person;
    }

    public void setPerson(Person person) {
        this.person = person;
    }

    public Integer getFeeSeason() {
        return feeSeason;
    }

    public void setFeeSeason(Integer feeSeason) {
        this.feeSeason = feeSeason;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }

    public Monitor getCreatedBy() {
        return createdBy;
    }

    public void setCreatedBy(Monitor createdBy) {
        this.createdBy = createdBy;
    }
}
