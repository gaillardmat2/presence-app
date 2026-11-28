package fr.clubsportif.presences.domain;

import jakarta.persistence.*;

import java.time.Instant;

/**
 * Un tarif de cotisation : ce qu'un membre doit, pour une saison.
 *
 * <h2>Plusieurs tarifs par saison</h2>
 * Un club en pratique rarement un seul : adulte et enfant, second membre d'une
 * famille, tarif reduit. Chaque tarif porte un libelle libre — c'est le club qui
 * nomme ses categories, pas l'application.
 *
 * <h2>Le cursus, facultatif</h2>
 * {@link #beltCategory} rattache un tarif a un cursus (adulte ou enfant). Rempli,
 * il permet de dire, pour chaque eleve, quel tarif le concerne sans qu'on ait a
 * le designer un par un. Laisse vide, le tarif reste disponible mais ne
 * s'applique a personne d'office : le club le choisira a la main.
 *
 * <h2>Le montant est un entier</h2>
 * En centimes, comme partout dans le livre. Un tarif en virgule flottante finit
 * par produire un reste du de 0,004 EUR, et une somme qui ne tombe pas juste
 * n'est pas exigible.
 */
@Entity
@Table(name = "fee_rate",
        uniqueConstraints = @UniqueConstraint(name = "uk_fee_rate_libelle",
                columnNames = {"club_id", "season", "label"}))
public class FeeRate {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "club_id", nullable = false)
    private Club club;

    /** L'annee de depart : 2025 vaut la saison 2025-2026. */
    @Column(nullable = false)
    private int season;

    @Column(nullable = false, length = 80)
    private String label;

    @Column(name = "amount_cents", nullable = false)
    private long amountCents;

    /** Le cursus concerne, ou null si le tarif ne s'attache a aucun. */
    @Enumerated(EnumType.STRING)
    @Column(name = "belt_category", length = 10)
    private BeltCategory beltCategory;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "created_by_id")
    private Monitor createdBy;

    /** « 120,00 », pour l'affichage. */
    @Transient
    public String getAmountLabel() {
        return String.format("%d,%02d", amountCents / 100, Math.abs(amountCents % 100));
    }

    @Transient
    public String getSeasonLabel() {
        return Season.label(season);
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

    public int getSeason() {
        return season;
    }

    public void setSeason(int season) {
        this.season = season;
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

    public BeltCategory getBeltCategory() {
        return beltCategory;
    }

    public void setBeltCategory(BeltCategory beltCategory) {
        this.beltCategory = beltCategory;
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
