package fr.clubsportif.presences.domain;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.time.Instant;

/**
 * « Cette personne a paye sa cotisation pour cette saison, dans ce club. »
 *
 * <p>L'existence de la ligne EST le oui ; son absence, le non. Pas de montant :
 * le club a voulu un oui ou un non, coche a la main. Voir {@code V43} et
 * {@code V46}.</p>
 *
 * <p>La personne fait foi. L'eleve reste renseigne quand la personne en a une
 * fiche, pour les exports qui lisent encore l'inscription. Un moniteur sans
 * fiche eleve n'a que la personne et le club.</p>
 */
@Entity
@Table(name = "cotisation_payee")
@Getter
@Setter
public class CotisationPayee {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /**
     * Facultatif depuis {@code V46} : un membre sans fiche eleve paie aussi.
     * Les lignes d'avant cette date en ont toutes une.
     */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "student_id")
    private Student student;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "person_id")
    private Person person;

    /**
     * Nullable en base pour qu'une sauvegarde anterieure a {@code V46} se
     * restaure. Les paiements enregistres par l'application le remplissent.
     */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "club_id")
    private Club club;

    /** L'annee ou la saison commence : 2026 pour 2026-2027. */
    @Column(nullable = false)
    private int season;

    @Column(name = "marked_at", nullable = false)
    private Instant markedAt = Instant.now();

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "marked_by_id")
    private Monitor markedBy;
}
