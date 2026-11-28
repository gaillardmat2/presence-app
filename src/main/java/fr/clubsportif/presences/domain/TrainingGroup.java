package fr.clubsportif.presences.domain;

import jakarta.persistence.*;
import jakarta.validation.constraints.NotBlank;

import java.time.Instant;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;

/**
 * Un groupe d'un club : des eleves, des moniteurs, et un moniteur responsable
 * qui recoit les alertes.
 *
 * <p>Les seances ont lieu les jours que porte le groupe — un ou deux, n'importe
 * lesquels de la semaine. La version 1 les tenait tous le dimanche, et cette
 * phrase est restee ecrite ici longtemps apres que ce n'etait plus vrai ; voir
 * {@link #getScheduleLabel()}, ou la meme supposition avait survecu dans du
 * code.</p>
 */
@Entity
@Table(name = "training_group")
public class TrainingGroup {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "club_id", nullable = false)
    private Club club;

    @NotBlank(message = "Le nom du groupe est obligatoire")
    @Column(nullable = false, length = 120)
    private String name;

    @Column(length = 120)
    private String location;

    /**
     * L'horaire par defaut du groupe : celui qui s'applique a un jour pour
     * lequel rien n'a ete precise. Voir {@link #horaires}.
     */
    @Column(name = "start_time")
    private LocalTime startTime = LocalTime.of(10, 0);

    @Column(name = "end_time")
    private LocalTime endTime = LocalTime.of(11, 30);

    /**
     * Les jours dont l'horaire s'ecarte du creneau general.
     *
     * <p>Un groupe a horaire unique n'a aucune ligne ici : imposer une saisie
     * jour par jour a la majorite pour servir la minorite aurait alourdi la
     * fiche de tout le monde. {@code EAGER} sans etat d'ame — un groupe en a
     * deux au plus, et ces heures s'affichent partout ou le groupe s'affiche.</p>
     */
    @OneToMany(mappedBy = "group", cascade = jakarta.persistence.CascadeType.ALL,
            orphanRemoval = true, fetch = FetchType.EAGER)
    private List<GroupHoraire> horaires = new ArrayList<>();

    /**
     * Moniteur responsable du groupe : destinataire des pop-up et des alertes
     * d'absences repetees. Doit appartenir a ce groupe.
     */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "responsible_monitor_id")
    private Monitor responsibleMonitor;

    @Column(nullable = false)
    private boolean active = true;

    /**
     * Compteur de variation du module Cours : incremente a chaque retour valide,
     * il seme le tirage des cours a venir. Voir
     * {@link fr.clubsportif.presences.service.CoursGenerationService}.
     */
    @Column(name = "cours_variation", nullable = false)
    private int coursVariation = 0;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    /**
     * Jours d'entrainement, en clair : « SUNDAY,SATURDAY ». Voir
     * {@link fr.clubsportif.presences.domain.TrainingDays} pour le format et la
     * regle qui s'y attache.
     */
    @Column(name = "training_days", nullable = false, length = 60)
    private String trainingDays = TrainingDays.DEFAULT;

    public java.util.Set<java.time.DayOfWeek> getDays() {
        return TrainingDays.parse(trainingDays);
    }

    public void setDays(java.util.Set<java.time.DayOfWeek> jours) {
        this.trainingDays = TrainingDays.format(jours);
    }

    /** « dimanche », « mardi et samedi ». */
    public String getDaysLabel() {
        return TrainingDays.label(getDays());
    }

    public boolean trainsOn(java.time.DayOfWeek jour) {
        return getDays().contains(jour);
    }


    // Pas de collection de moniteurs ici : depuis les clubs multiples, un
    // moniteur est rattache a un groupe par son ClubMembership, et non plus
    // directement. Cette collection n'etait utilisee nulle part ; ceux du groupe
    // se lisent par MonitorRepository.findByGroup..., qui fait la jointure.

    @OneToMany(mappedBy = "group")
    private List<Student> students = new ArrayList<>();

    /**
     * L'horaire du groupe en une phrase : « Mardi et jeudi · 18h30 – 20h00 ».
     *
     * <h2>Le jour se lit, il ne se suppose plus</h2>
     * Cette methode ecrivait « Dimanche » en dur. C'etait vrai de la version 1,
     * ou tous les cours avaient lieu le dimanche, et c'est reste ecrit apres
     * que les groupes ont eu leurs propres jours : le tableau de bord annoncait
     * donc dimanche pour un groupe du mardi, et rien dans l'ecran ne permettait
     * de s'en apercevoir — les heures, elles, etaient bien celles du groupe.
     * Une valeur fausse a cote de deux valeurs justes est la pire des trois.
     *
     * <p>Les heures viennent du groupe et n'ont jamais ete en cause ; elles
     * changent seulement de forme, « 18h30 » plutot que « 18:30:00 ». Un
     * groupe sans heure enregistree n'affiche que ses jours, au lieu de les
     * perdre tous les deux comme avant.</p>
     */
    public String getScheduleLabel() {
        java.util.Set<java.time.DayOfWeek> jours = getDays();
        if (jours.isEmpty()) {
            return heuresLabel(startTime, endTime);
        }

        // Tant que tous les jours partagent le meme creneau, la phrase reste
        // celle d'avant : « Mardi et jeudi · 18h30 – 20h00 ». Des qu'ils
        // different, elle se decompose jour par jour — « Mardi 18h30 – 20h00 ·
        // Dimanche 10h – 11h30 ». Fondre deux creneaux differents en une seule
        // plage aurait affiche une heure fausse la moitie du temps, et c'est
        // exactement ce que faisait la version precedente.
        if (horaireUniforme(jours)) {
            String libelle = TrainingDays.label(jours);
            String tete = libelle.isEmpty()
                    ? "" : Character.toUpperCase(libelle.charAt(0)) + libelle.substring(1);
            String heures = heuresLabel(debutDe(premier(jours)), finDe(premier(jours)));
            if (heures.isEmpty()) {
                return tete;
            }
            return tete.isEmpty() ? heures : tete + " · " + heures;
        }

        StringBuilder phrase = new StringBuilder();
        for (java.time.DayOfWeek jour : jours) {
            if (phrase.length() > 0) {
                phrase.append(" · ");
            }
            String nom = TrainingDays.label(jour);
            phrase.append(nom.isEmpty()
                    ? "" : Character.toUpperCase(nom.charAt(0)) + nom.substring(1));
            String heures = heuresLabel(debutDe(jour), finDe(jour));
            if (!heures.isEmpty()) {
                phrase.append(' ').append(heures);
            }
        }
        return phrase.toString();
    }

    /** L'heure de debut de ce jour-la : celle du jour si elle existe, sinon celle du groupe. */
    public LocalTime debutDe(java.time.DayOfWeek jour) {
        GroupHoraire propre = horaireDe(jour);
        return propre == null || propre.getDebut() == null ? startTime : propre.getDebut();
    }

    public LocalTime finDe(java.time.DayOfWeek jour) {
        GroupHoraire propre = horaireDe(jour);
        return propre == null || propre.getFin() == null ? endTime : propre.getFin();
    }

    /** « 18h30 – 20h00 » pour ce jour-la, ou une chaine vide. */
    public String horaireLabelDe(java.time.DayOfWeek jour) {
        return heuresLabel(debutDe(jour), finDe(jour));
    }

    public GroupHoraire horaireDe(java.time.DayOfWeek jour) {
        if (jour == null) {
            return null;
        }
        for (GroupHoraire horaire : horaires) {
            if (horaire.getJour() == jour) {
                return horaire;
            }
        }
        return null;
    }

    /**
     * Pose l'horaire d'un jour. Deux heures nulles effacent la ligne : une
     * exception qui ne dit plus rien n'est plus une exception, et la garder
     * ferait croire, en relisant la fiche, que ce jour a un creneau a lui.
     */
    public void definirHoraire(java.time.DayOfWeek jour, LocalTime debut, LocalTime fin) {
        if (jour == null) {
            return;
        }
        GroupHoraire existant = horaireDe(jour);
        if (debut == null && fin == null) {
            if (existant != null) {
                horaires.remove(existant);
            }
            return;
        }
        if (existant == null) {
            existant = new GroupHoraire();
            existant.setGroup(this);
            existant.setJour(jour);
            horaires.add(existant);
        }
        existant.setDebut(debut);
        existant.setFin(fin);
    }

    /** Retire les horaires des jours que le groupe n'a plus. */
    public void nettoyerHoraires() {
        java.util.Set<java.time.DayOfWeek> jours = getDays();
        horaires.removeIf(horaire -> horaire.getJour() == null
                || !jours.contains(horaire.getJour())
                || horaire.estVide());
    }

    private boolean horaireUniforme(java.util.Set<java.time.DayOfWeek> jours) {
        java.time.DayOfWeek reference = premier(jours);
        for (java.time.DayOfWeek jour : jours) {
            if (!java.util.Objects.equals(debutDe(jour), debutDe(reference))
                    || !java.util.Objects.equals(finDe(jour), finDe(reference))) {
                return false;
            }
        }
        return true;
    }

    private static java.time.DayOfWeek premier(java.util.Set<java.time.DayOfWeek> jours) {
        return jours.iterator().next();
    }

    /** « 18h30 – 20h00 », « a partir de 10h », ou rien. */
    private static String heuresLabel(LocalTime debut, LocalTime fin) {
        if (debut == null && fin == null) {
            return "";
        }
        if (fin == null) {
            return "à partir de " + heure(debut);
        }
        if (debut == null) {
            return "jusqu'à " + heure(fin);
        }
        return heure(debut) + " – " + heure(fin);
    }

    /** L'heure a la francaise : « 10h » a l'heure pile, « 18h30 » sinon. */
    private static String heure(LocalTime moment) {
        return moment.getMinute() == 0
                ? moment.getHour() + "h"
                : String.format("%dh%02d", moment.getHour(), moment.getMinute());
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

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getLocation() {
        return location;
    }

    public void setLocation(String location) {
        this.location = location;
    }

    public LocalTime getStartTime() {
        return startTime;
    }

    public void setStartTime(LocalTime startTime) {
        this.startTime = startTime;
    }

    public LocalTime getEndTime() {
        return endTime;
    }

    public void setEndTime(LocalTime endTime) {
        this.endTime = endTime;
    }

    public List<GroupHoraire> getHoraires() {
        return horaires;
    }

    public void setHoraires(List<GroupHoraire> horaires) {
        this.horaires = horaires;
    }

    public Monitor getResponsibleMonitor() {
        return responsibleMonitor;
    }

    public void setResponsibleMonitor(Monitor responsibleMonitor) {
        this.responsibleMonitor = responsibleMonitor;
    }

    public boolean isActive() {
        return active;
    }

    public void setActive(boolean active) {
        this.active = active;
    }

    public int getCoursVariation() {
        return coursVariation;
    }

    public void setCoursVariation(int coursVariation) {
        this.coursVariation = coursVariation;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }

    public String getTrainingDays() {
        return trainingDays;
    }

    public void setTrainingDays(String trainingDays) {
        this.trainingDays = trainingDays;
    }

    public List<Student> getStudents() {
        return students;
    }

    public void setStudents(List<Student> students) {
        this.students = students;
    }
}
