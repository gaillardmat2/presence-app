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
import jakarta.persistence.UniqueConstraint;

import java.time.DayOfWeek;
import java.time.LocalTime;

/**
 * L'horaire d'un groupe, un jour donne.
 *
 * <h2>Ce qu'elle corrige</h2>
 * Un groupe portait une seule paire d'heures pour tous ses jours. Le cas
 * courant — mardi 18h30-20h, dimanche 10h-11h30 — n'entrait pas dedans : meme
 * public, meme moniteur, meme travail, mais deux creneaux. Il fallait choisir
 * l'horaire le moins faux, et la feuille d'appel du dimanche annoncait 18h30.
 *
 * <h2>Une exception, pas une obligation</h2>
 * Une ligne n'existe que pour un jour dont l'horaire <strong>differe</strong> du
 * creneau general du groupe. Un groupe a horaire unique n'en a aucune, et se
 * regle toujours en deux champs. C'est ce qui evite d'imposer une saisie jour
 * par jour a la majorite pour servir la minorite.
 */
@Entity
@Table(name = "training_group_horaire",
        uniqueConstraints = @UniqueConstraint(name = "uk_group_horaire_jour",
                columnNames = {"group_id", "day_of_week"}))
public class GroupHoraire {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "group_id", nullable = false)
    private TrainingGroup group;

    @Enumerated(EnumType.STRING)
    @Column(name = "day_of_week", nullable = false, length = 12)
    private DayOfWeek jour;

    @Column(name = "start_time")
    private LocalTime debut;

    @Column(name = "end_time")
    private LocalTime fin;

    /** Vraie quand la ligne ne dit rien : elle n'a alors pas lieu d'exister. */
    public boolean estVide() {
        return debut == null && fin == null;
    }

    // ----------------------------------------------------------- accesseurs

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public TrainingGroup getGroup() {
        return group;
    }

    public void setGroup(TrainingGroup group) {
        this.group = group;
    }

    public DayOfWeek getJour() {
        return jour;
    }

    public void setJour(DayOfWeek jour) {
        this.jour = jour;
    }

    public LocalTime getDebut() {
        return debut;
    }

    public void setDebut(LocalTime debut) {
        this.debut = debut;
    }

    public LocalTime getFin() {
        return fin;
    }

    public void setFin(LocalTime fin) {
        this.fin = fin;
    }
}
