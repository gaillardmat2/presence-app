package fr.clubsportif.presences.domain;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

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
@Getter
@Setter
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

    @Column(length = 500)
    private String notes;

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
}
