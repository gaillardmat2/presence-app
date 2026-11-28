package fr.clubsportif.presences.domain;

import jakarta.persistence.*;

import java.time.Instant;

/**
 * Ce qu'il y avait en caisse et en banque au 1er janvier.
 *
 * <h2>Pourquoi il se saisit et ne se calcule pas</h2>
 * Le livre ne contient que les <em>mouvements</em> de l'exercice. Il sait ce qui
 * est entre et ce qui est sorti, jamais ce qu'il y avait avant : un club qui
 * commence a tenir ses comptes ici en janvier n'a nulle part les milliers
 * d'euros qui dormaient deja sur son compte. Sans cette saisie, le tableau de
 * bord affiche une variation en la faisant passer pour un solde.
 *
 * <h2>Deux endroits, deux montants</h2>
 * La banque se lit sur un extrait, la caisse en ouvrant une boite. Les
 * additionner des la saisie aurait rendu impossible le rapprochement de l'un
 * sans l'autre.
 */
@Entity
@Table(name = "opening_balance",
        uniqueConstraints = @UniqueConstraint(name = "uk_ouverture_annee",
                columnNames = {"club_id", "year"}))
public class OpeningBalance {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "club_id", nullable = false)
    private Club club;

    /** L'exercice dont c'est l'ouverture : 2026 vaut le 1er janvier 2026. */
    @Column(name = "year", nullable = false)
    private int year;

    /** Peut etre negatif : un compte a decouvert existe. */
    @Column(name = "bank_cents", nullable = false)
    private long bankCents;

    @Column(name = "cash_cents", nullable = false)
    private long cashCents;

    /** D'ou vient le chiffre : « extrait ING n° 1 du 02/01/2026 ». */
    @Column(length = 500)
    private String note;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "created_by_id")
    private Monitor createdBy;

    @Transient
    public long getTotalCents() {
        return bankCents + cashCents;
    }

    @Transient
    public String getBankLabel() {
        return Montants.format(bankCents);
    }

    @Transient
    public String getCashLabel() {
        return Montants.format(cashCents);
    }

    @Transient
    public String getTotalLabel() {
        return Montants.format(getTotalCents());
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

    public int getYear() {
        return year;
    }

    public void setYear(int year) {
        this.year = year;
    }

    public long getBankCents() {
        return bankCents;
    }

    public void setBankCents(long bankCents) {
        this.bankCents = bankCents;
    }

    public long getCashCents() {
        return cashCents;
    }

    public void setCashCents(long cashCents) {
        this.cashCents = cashCents;
    }

    public String getNote() {
        return note;
    }

    public void setNote(String note) {
        this.note = note;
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
