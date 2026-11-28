package fr.clubsportif.presences.web.form;

import fr.clubsportif.presences.domain.CashDirection;
import fr.clubsportif.presences.domain.CashEntry;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.springframework.format.annotation.DateTimeFormat;

import java.time.LocalDate;

/**
 * Un mouvement en cours de saisie.
 *
 * <h2>Le montant est un texte</h2>
 * Volontairement. Un champ numerique aurait impose le point decimal la ou tout
 * le monde tape une virgule, et refuse « 12,50 » sans dire pourquoi. Le texte
 * est lu par {@link #centimes()}, qui accepte les deux et rend l'entier de
 * centimes que la base attend.
 */
public class CashEntryForm {

    private Long id;

    @NotNull(message = "Le club est obligatoire")
    private Long clubId;

    @NotNull(message = "Le sens du mouvement est obligatoire")
    private CashDirection direction = CashDirection.DEPENSE;

    @NotBlank(message = "La rubrique est obligatoire")
    private String category;

    @NotNull(message = "La date est obligatoire")
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
    private LocalDate entryDate = LocalDate.now();

    @NotBlank(message = "Le libellé est obligatoire")
    private String label;

    @NotBlank(message = "Le montant est obligatoire")
    private String amount;

    @NotBlank(message = "Le moyen de paiement est obligatoire")
    private String paymentMethod = "BANQUE";

    private String documentRef;

    /**
     * La ligne du plan comptable choisie dans la liste.
     *
     * <p>Le champ existait a l'ecran mais pas ici : la liste n'avait pas de
     * {@code name}, elle n'etait donc jamais envoyee, et le choix se perdait
     * entre l'enregistrement et la reouverture de la fiche.</p>
     */
    private String planLine;

    private String notes;

    /** Communication structuree, IBAN et nom de la contrepartie : ce qui servira au rapprochement. */
    private String structuredReference;

    private String counterpartyIban;

    private String counterpartyName;

    /**
     * La ligne d'extrait bancaire d'ou vient cette saisie, s'il y en a une.
     * Enregistree, elle rapproche la ligne du mouvement en une seule fois : le
     * livre se remplit et la banque se pointe du meme geste.
     */
    private Long bankLineId;

    /**
     * Le montant en centimes, ou -1 si la saisie n'est pas un montant.
     *
     * <p>Accepte « 12,50 », « 12.50 », « 12 » et les espaces de milliers. Refuse
     * le signe : le sens du mouvement le porte deja, et un montant negatif dans
     * un livre est une faute qui ne se voit qu'a la totalisation.</p>
     */
    public long centimes() {
        if (amount == null) {
            return -1;
        }
        // Espaces ordinaires ET insecables : un montant colle depuis un tableur
        // arrive avec des separateurs de milliers qu'on ne voit pas.
        String propre = amount.trim()
                .replaceAll("[\\s\\u00A0]", "")
                .replace('.', ',');
        if (propre.isEmpty() || !propre.matches("\\d+(,\\d{1,2})?")) {
            return -1;
        }
        int virgule = propre.indexOf(',');
        if (virgule < 0) {
            return Long.parseLong(propre) * 100;
        }
        String entiers = propre.substring(0, virgule);
        String decimales = propre.substring(virgule + 1);
        if (decimales.length() == 1) {
            decimales = decimales + "0";
        }
        return Long.parseLong(entiers) * 100 + Long.parseLong(decimales);
    }

    /** Reprend un mouvement existant pour le modifier. */
    public static CashEntryForm of(CashEntry entry) {
        CashEntryForm form = new CashEntryForm();
        form.setId(entry.getId());
        form.setClubId(entry.getClub() == null ? null : entry.getClub().getId());
        form.setDirection(entry.getDirection());
        form.setCategory(entry.getCategory() == null ? null : entry.getCategory().name());
        form.setEntryDate(entry.getEntryDate());
        form.setLabel(entry.getLabel());
        form.setAmount(entry.getAmountLabel());
        form.setPaymentMethod(entry.getPaymentMethod() == null ? "BANQUE" : entry.getPaymentMethod().name());
        form.setDocumentRef(entry.getDocumentRef());
        form.setPlanLine(entry.getPlanLine());
        form.setNotes(entry.getNotes());
        form.setStructuredReference(entry.getStructuredReference());
        form.setCounterpartyIban(entry.getCounterpartyIban());
        form.setCounterpartyName(entry.getCounterpartyName());
        return form;
    }

    // ----------------------------------------------------------- accesseurs

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public Long getClubId() {
        return clubId;
    }

    public void setClubId(Long clubId) {
        this.clubId = clubId;
    }

    public CashDirection getDirection() {
        return direction;
    }

    public void setDirection(CashDirection direction) {
        this.direction = direction;
    }

    public String getCategory() {
        return category;
    }

    public void setCategory(String category) {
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

    public String getAmount() {
        return amount;
    }

    public void setAmount(String amount) {
        this.amount = amount;
    }

    public String getPaymentMethod() {
        return paymentMethod;
    }

    public void setPaymentMethod(String paymentMethod) {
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

    public Long getBankLineId() {
        return bankLineId;
    }

    public void setBankLineId(Long bankLineId) {
        this.bankLineId = bankLineId;
    }
}
