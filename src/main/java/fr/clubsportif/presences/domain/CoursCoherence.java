package fr.clubsportif.presences.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

import java.time.Instant;

/**
 * Ce que l'assistant pense du catalogue d'un club : quelles defenses se
 * tiennent ensemble dans un meme cours.
 *
 * <h2>Pourquoi c'est stocke, et pas demande a chaque fois</h2>
 * Le club veut des cours dont les defenses se tiennent : pas quatre projections
 * d'affilee, pas deux gestes qui se contredisent. C'est un jugement technique,
 * et c'est ce qu'on demande a l'IA. Mais le demander a chaque cours genere
 * ferait une quarantaine d'appels reseau pour une saison — plusieurs minutes
 * d'attente sur un bouton, pour un resultat qui ne change pas d'un cours a
 * l'autre puisqu'il porte sur le <strong>catalogue</strong>, pas sur le cours.
 *
 * <h2>Quand elle se refait</h2>
 * Quand le programme a change — c'est {@link #empreinte} qui le dit — ou quand
 * le rendez-vous inscrit dans {@link #aRefaireLe} est passe. Ce rendez-vous est
 * tire au hasard entre trois et six semaines : fixe, tous les clubs auraient
 * rafraichi le meme jour, et une analyse qui se refait toujours au meme moment
 * finit par se refaire pour rien.
 *
 * <p>Une date seule n'aurait pas suffi : ajouter dix defenses le lendemain
 * d'une analyse la rend fausse sans la vieillir d'un jour.</p>
 */
@Entity
@Table(name = "cours_coherence",
        uniqueConstraints = @UniqueConstraint(name = "uk_cours_coherence_club",
                columnNames = "club_id"))
public class CoursCoherence {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "club_id", nullable = false)
    private Club club;

    /** L'etat du catalogue au moment de l'analyse. Different : analyse perimee. */
    @Column(nullable = false, length = 80)
    private String empreinte;

    /**
     * Le JSON rendu par l'assistant, tel qu'il a ete recu et verifie.
     *
     * <p>La colonne s'appelle {@code analyse_json} et non {@code analyse} :
     * ANALYSE est un mot reserve de PostgreSQL, et la creation de la table
     * echouait sur une erreur de syntaxe qui designait la ligne suivante.</p>
     */
    @Column(name = "analyse_json", columnDefinition = "text")
    private String analyse;

    @Column(name = "analysee_le", nullable = false)
    private Instant analyseeLe = Instant.now();

    @Column(name = "a_refaire_le")
    private Instant aRefaireLe;

    /** Perimee : le programme a bouge, ou le rendez-vous est passe. */
    public boolean perimee(String empreinteActuelle) {
        if (empreinte == null || !empreinte.equals(empreinteActuelle)) {
            return true;
        }
        return aRefaireLe != null && Instant.now().isAfter(aRefaireLe);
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

    public String getEmpreinte() {
        return empreinte;
    }

    public void setEmpreinte(String empreinte) {
        this.empreinte = empreinte;
    }

    public String getAnalyse() {
        return analyse;
    }

    public void setAnalyse(String analyse) {
        this.analyse = analyse;
    }

    public Instant getAnalyseeLe() {
        return analyseeLe;
    }

    public void setAnalyseeLe(Instant analyseeLe) {
        this.analyseeLe = analyseeLe;
    }

    public Instant getARefaireLe() {
        return aRefaireLe;
    }

    public void setARefaireLe(Instant aRefaireLe) {
        this.aRefaireLe = aRefaireLe;
    }
}
