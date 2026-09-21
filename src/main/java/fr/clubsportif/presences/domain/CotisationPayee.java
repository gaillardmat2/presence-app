package fr.clubsportif.presences.domain;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.time.Instant;

/**
 * « Cet eleve a paye sa cotisation pour cette saison. »
 *
 * <p>L'existence de la ligne EST le oui ; son absence, le non. Pas de montant :
 * le club a voulu un oui ou un non, coche a la main. Voir {@code V43}.</p>
 */
@Entity
@Table(name = "cotisation_payee")
@Getter
@Setter
public class CotisationPayee {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "student_id", nullable = false)
    private Student student;

    /** L'annee ou la saison commence : 2026 pour 2026-2027. */
    @Column(nullable = false)
    private int season;

    @Column(name = "marked_at", nullable = false)
    private Instant markedAt = Instant.now();

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "marked_by_id")
    private Monitor markedBy;
}
