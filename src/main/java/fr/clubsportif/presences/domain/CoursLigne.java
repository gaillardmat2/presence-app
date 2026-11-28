package fr.clubsportif.presences.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/**
 * Une ligne d'un cours : une defense a travailler, pour une ceinture donnee,
 * avec la cle finale retenue ce jour-la.
 *
 * <h2>Pourquoi la cle finale est copiee ici</h2>
 * La technique en propose plusieurs ; le cours en retient une. Ecrire laquelle
 * sur la ligne, plutot que de repiocher a l'affichage, garantit qu'un cours
 * relu six mois plus tard montre ce qui a reellement ete travaille. Un tirage
 * refait a chaque affichage aurait donne un cours different a chaque ouverture
 * de la page — et un commentaire qui ne parle plus de rien.
 */
@Entity
@Table(name = "cours_ligne")
public class CoursLigne {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "seance_id", nullable = false)
    private CoursSeance seance;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 40)
    private Belt niveau;

    /**
     * L'ordre d'apparition dans le bloc de sa ceinture.
     *
     * <p>La colonne s'appelle {@code rang} et non {@code position} : ce dernier
     * est un mot-cle SQL, accepte par PostgreSQL mais pas partout, et un nom de
     * colonne qu'il faut citer entre guillemets finit toujours par etre oublie
     * quelque part.</p>
     */
    @Column(name = "rang", nullable = false)
    private int rang;

    @ManyToOne(fetch = FetchType.EAGER, optional = false)
    @JoinColumn(name = "technique_id", nullable = false)
    private CoursTechnique technique;

    @ManyToOne(fetch = FetchType.EAGER)
    @JoinColumn(name = "cle_id")
    private CoursCleFinale cleFinale;

    public String getDefense() {
        return technique == null ? "" : technique.getNom();
    }

    public String getFamilleLabel() {
        return technique == null || technique.getFamille() == null
                ? "" : technique.getFamille().getLabel();
    }

    public String getCleLabel() {
        return cleFinale == null ? "" : cleFinale.getNom();
    }

    /** Vraie quand la technique vient d'une ceinture inferieure : c'est une revision. */
    public boolean isRevision() {
        return technique != null && technique.getNiveau() != null
                && niveau != null && technique.getNiveau() != niveau;
    }

    public String getNiveauSource() {
        return technique == null || technique.getNiveau() == null
                ? "" : technique.getNiveau().getLabel();
    }

    // ----------------------------------------------------------- accesseurs

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public CoursSeance getSeance() {
        return seance;
    }

    public void setSeance(CoursSeance seance) {
        this.seance = seance;
    }

    public Belt getNiveau() {
        return niveau;
    }

    public void setNiveau(Belt niveau) {
        this.niveau = niveau;
    }

    public int getRang() {
        return rang;
    }

    public void setRang(int rang) {
        this.rang = rang;
    }

    public CoursTechnique getTechnique() {
        return technique;
    }

    public void setTechnique(CoursTechnique technique) {
        this.technique = technique;
    }

    public CoursCleFinale getCleFinale() {
        return cleFinale;
    }

    public void setCleFinale(CoursCleFinale cleFinale) {
        this.cleFinale = cleFinale;
    }
}
