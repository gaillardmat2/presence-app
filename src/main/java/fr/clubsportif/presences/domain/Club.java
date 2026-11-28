package fr.clubsportif.presences.domain;

import jakarta.persistence.*;
import jakarta.validation.constraints.NotBlank;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * Un club sportif. L'application est multi-clubs : chaque club est etanche,
 * un moniteur n'appartient qu'a un seul club.
 */
@Entity
@Table(name = "club")
public class Club {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @NotBlank(message = "Le nom du club est obligatoire")
    @Column(nullable = false, length = 120)
    private String name;

    @Column(length = 120)
    private String city;

    /**
     * Le compte du club. Il identifie les extraits qui le concernent :
     * importer un CODA dans le mauvais club est le genre d'erreur qu'on ne voit
     * qu'au moment du depot des comptes.
     */
    @Column(length = 40)
    private String iban;

    @Column(name = "bank_name", length = 80)
    private String bankName;

    @Column(name = "contact_email", length = 180)
    private String contactEmail;

    /**
     * Le numero d'entreprise (BCE) de l'association. Une variable de la fiche
     * du club, reprise telle quelle sur la page de garde des comptes imprimes
     * et exportes — jamais ecrite en dur dans un gabarit.
     */
    @Column(name = "numero_entreprise", length = 20)
    private String numeroEntreprise;

    /**
     * L'intitule affiche en tete de la page de garde des comptes, quand il
     * doit differer du nom du club tel qu'affiche partout ailleurs dans
     * l'application — l'intitule officiel exact de l'ASBL, par exemple. Se
     * modifie directement depuis l'ecran Comptes, pas ici : contrairement au
     * numero d'entreprise, ce n'est pas une donnee d'identification du club
     * mais un reglage de mise en forme d'un document en particulier.
     */
    @Column(name = "comptes_intitule", length = 150)
    private String comptesIntitule;

    /** Une ligne d'adresse ou de coordonnees, sous l'intitule. Facultative. */
    @Column(name = "comptes_adresse", length = 200)
    private String comptesAdresse;

    /**
     * Le titre du document, avant l'annee — « Comptes » par defaut. Un club
     * peut preferer « Comptes de l'exercice » ou toute autre formule.
     */
    @Column(name = "comptes_titre", length = 60)
    private String comptesTitre;

    /** Une mention libre affichee en bas de la page de garde. Facultative. */
    @Column(name = "comptes_mention_libre", length = 500)
    private String comptesMentionLibre;

    /*
     * ------------------------------------------------ convention de volontariat
     *
     * Ce que la convention dit de l'ORGANISATION. Le numero d'entreprise et
     * l'IBAN n'y figurent pas : ils existent deja plus haut, et les redemander
     * ici les ferait diverger le jour ou l'un des deux serait corrige.
     *
     * Tout est facultatif. Une donnee absente retire sa ligne de la convention
     * plutot que d'y laisser un champ vide — meme regle que la page de garde.
     */

    /** Le siege social, tel qu'il doit apparaitre sur la convention. */
    @Column(name = "convention_siege", length = 200)
    private String conventionSiege;

    /** Le telephone de contact de l'association. */
    @Column(name = "convention_telephone", length = 60)
    private String conventionTelephone;

    /** « asbl », « association de fait »... Le statut juridique, en clair. */
    @Column(name = "convention_statut", length = 120)
    private String conventionStatut;

    /** Le but de l'organisation — « promotion des arts martiaux ». */
    @Column(name = "convention_but", length = 300)
    private String conventionBut;

    /** La nature de l'activite volontaire — « Ju-Jutsu ». */
    @Column(name = "convention_activite", length = 200)
    private String conventionActivite;

    /** Le lieu ou l'activite s'exerce — « Hall omnisport de Ciney ». */
    @Column(name = "convention_lieu", length = 200)
    private String conventionLieu;

    /**
     * L'assureur en responsabilite extracontractuelle, et le numero de police.
     * La loi du 3 juillet 2005 impose cette couverture au volontariat : la
     * convention la nomme, c'est donc une donnee du club et non un texte fixe.
     */
    @Column(name = "convention_assureur", length = 120)
    private String conventionAssureur;

    @Column(name = "convention_police", length = 60)
    private String conventionPolice;

    /** L'intitule effectivement affiche : le sien, ou a defaut le nom du club. */
    public String getComptesIntituleEffectif() {
        return comptesIntitule == null || comptesIntitule.isBlank() ? getDisplayName() : comptesIntitule;
    }

    /** Le titre effectivement affiche : le sien, ou a defaut « Comptes ». */
    public String getComptesTitreEffectif() {
        return comptesTitre == null || comptesTitre.isBlank() ? "Comptes" : comptesTitre;
    }

    @Column(nullable = false)
    private boolean active = true;

    /**
     * Jours ou ce club tient cours. Choisis a la creation, modifiables ensuite.
     *
     * <p>C'est ce qui a remplace la liste ecrite en dur : un club qui donne
     * cours le jeudi n'a plus besoin qu'on recompile pour lui.</p>
     */
    @Column(name = "training_days", nullable = false, length = 80)
    private String trainingDays = TrainingDays.DEFAULT;

    /** Nom du premier groupe de jours, « Dimanche » par exemple. */
    @Column(name = "track_a_name", length = 60)
    private String trackAName;

    @Column(name = "track_a_days", length = 80)
    private String trackADays;

    /** Nom du second groupe, « Semaine » par exemple. */
    @Column(name = "track_b_name", length = 60)
    private String trackBName;

    @Column(name = "track_b_days", length = 80)
    private String trackBDays;

    public java.util.Set<java.time.DayOfWeek> getDays() {
        return TrainingDays.parse(trainingDays);
    }

    public void setDays(java.util.Set<java.time.DayOfWeek> jours) {
        this.trainingDays = TrainingDays.format(jours);
    }

    public String getDaysLabel() {
        return TrainingDays.label(getDays());
    }

    public java.util.Set<java.time.DayOfWeek> getTrackADaysSet() {
        return TrainingDays.parse(trackADays);
    }

    public java.util.Set<java.time.DayOfWeek> getTrackBDaysSet() {
        return TrainingDays.parse(trackBDays);
    }

    /**
     * Jours ou encadrer suppose la ceinture noire.
     *
     * <p>Vide par defaut : aucune restriction tant qu'un club n'en declare pas.
     * La regle vient d'un club — « en semaine, il faut la noire » — mais
     * « la semaine » ne designe pas les memes jours partout, et un club du jeudi
     * n'a pas a heriter du decoupage d'un autre. Elle est donc une donnee, comme
     * les jours de cours eux-memes.</p>
     */
    @Column(name = "black_belt_days", nullable = false, length = 80)
    private String blackBeltDays = "";

    public java.util.Set<java.time.DayOfWeek> getBlackBeltDaysSet() {
        return TrainingDays.parse(blackBeltDays);
    }

    public void setBlackBeltDaysSet(java.util.Set<java.time.DayOfWeek> jours) {
        this.blackBeltDays = TrainingDays.format(jours);
    }

    /** Ce jour-la, encadrer demande-t-il la ceinture noire ? */
    public boolean requiresBlackBelt(java.time.DayOfWeek jour) {
        return jour != null && getBlackBeltDaysSet().contains(jour);
    }

    /** Les jours demandes qui exigent la noire. Vide : rien a verifier. */
    public java.util.Set<java.time.DayOfWeek> blackBeltDaysAmong(java.util.Set<java.time.DayOfWeek> jours) {
        java.util.Set<java.time.DayOfWeek> exiges = new java.util.LinkedHashSet<>();
        if (jours == null) {
            return exiges;
        }
        for (java.time.DayOfWeek jour : jours) {
            if (requiresBlackBelt(jour)) {
                exiges.add(jour);
            }
        }
        return exiges;
    }

    public boolean hasBlackBeltDays() {
        return !getBlackBeltDaysSet().isEmpty();
    }

    public String getBlackBeltDaysLabel() {
        return TrainingDays.label(getBlackBeltDaysSet());
    }

    /** Le club impose-t-il une repartition des eleves ? */
    public boolean hasTracks() {
        return !getTrackADaysSet().isEmpty() || !getTrackBDaysSet().isEmpty();
    }

    /**
     * Les jours demandes pour un eleve sont-ils acceptables dans ce club ?
     *
     * <p>Sans groupes definis, tout est permis. Avec des groupes, les jours
     * doivent tenir <strong>entierement dans un seul</strong> : c'est ce qui
     * empeche un eleve du dimanche de venir aussi en semaine, sans que la regle
     * soit ecrite dans le code.</p>
     */
    public boolean acceptsForStudent(java.util.Set<java.time.DayOfWeek> jours) {
        if (jours == null || jours.isEmpty()) {
            return false;
        }
        if (!getDays().containsAll(jours)) {
            return false;
        }
        if (!hasTracks()) {
            return true;
        }
        return TrainingDays.contient(getTrackADaysSet(), jours)
                || TrainingDays.contient(getTrackBDaysSet(), jours);
    }

    /**
     * La phrase d'aide sous les cases de jours, sur une fiche eleve.
     *
     * <p>Elle est ici et non dans le gabarit, et c'est une lecon payee : ecrite
     * dans l'appel de fragment, avec un ternaire et deux textes entre barres
     * verticales, elle ne se laissait pas analyser par Thymeleaf — la fiche
     * eleve tombait en erreur 500, et rien ne le disait avant la production.
     * Un appel de fragment ne recoit plus que des expressions simples.</p>
     */
    public String getStudentDaysHint() {
        if (!hasTracks()) {
            return "Les jours où cet élève vient. Il n'apparaît que sur les feuilles de ces jours-là.";
        }
        return "Les jours doivent tenir entièrement dans un seul groupe : " + tracksLabel()
                + ". L'élève n'apparaît que sur les feuilles de ses jours.";
    }

    /** Phrase d'explication quand un choix est refuse. */
    public String tracksLabel() {
        if (!hasTracks()) {
            return "";
        }
        StringBuilder texte = new StringBuilder();
        if (!getTrackADaysSet().isEmpty()) {
            texte.append(trackAName == null ? "Groupe 1" : trackAName)
                    .append(" (").append(TrainingDays.label(getTrackADaysSet())).append(")");
        }
        if (!getTrackBDaysSet().isEmpty()) {
            if (texte.length() > 0) {
                texte.append(" ou ");
            }
            texte.append(trackBName == null ? "Groupe 2" : trackBName)
                    .append(" (").append(TrainingDays.label(getTrackBDaysSet())).append(")");
        }
        return texte.toString();
    }

    /**
     * Surcharge du seuil d'absences consecutives declenchant une alerte.
     * Null : on utilise le parametre systeme defini par le sysadmin.
     */
    @Column(name = "absence_threshold_weeks")
    private Integer absenceThresholdWeeks;

    /**
     * Les mutualites que ce club rencontre et que l'application ne connait pas,
     * une par ligne.
     *
     * <p>Elles servent a <strong>reconnaitre</strong> un versement de cotisation
     * dans un extrait bancaire, jamais a decrire quelqu'un : aucune mutuelle
     * n'est rattachee a une personne ni inscrite sur sa fiche. L'affiliation a
     * une mutualite est une donnee de sante, et n'a pas sa place dans un
     * logiciel de club.</p>
     */
    @Column(name = "mutuelles", length = 600)
    private String mutuelles;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    @OneToMany(mappedBy = "club")
    private List<TrainingGroup> groups = new ArrayList<>();

    public String getDisplayName() {
        return city == null || city.isBlank() ? name : name + " (" + city + ")";
    }

    // ----------------------------------------------------------- accesseurs

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getCity() {
        return city;
    }

    public void setCity(String city) {
        this.city = city;
    }

    public String getIban() {
        return iban;
    }

    public void setIban(String iban) {
        this.iban = iban;
    }

    public String getBankName() {
        return bankName;
    }

    public void setBankName(String bankName) {
        this.bankName = bankName;
    }

    public String getContactEmail() {
        return contactEmail;
    }

    public void setContactEmail(String contactEmail) {
        this.contactEmail = contactEmail;
    }

    public String getNumeroEntreprise() {
        return numeroEntreprise;
    }

    public void setNumeroEntreprise(String numeroEntreprise) {
        this.numeroEntreprise = numeroEntreprise;
    }

    public String getComptesIntitule() {
        return comptesIntitule;
    }

    public void setComptesIntitule(String comptesIntitule) {
        this.comptesIntitule = comptesIntitule;
    }

    public String getComptesAdresse() {
        return comptesAdresse;
    }

    public void setComptesAdresse(String comptesAdresse) {
        this.comptesAdresse = comptesAdresse;
    }

    public String getComptesTitre() {
        return comptesTitre;
    }

    public void setComptesTitre(String comptesTitre) {
        this.comptesTitre = comptesTitre;
    }

    public String getComptesMentionLibre() {
        return comptesMentionLibre;
    }

    public void setComptesMentionLibre(String comptesMentionLibre) {
        this.comptesMentionLibre = comptesMentionLibre;
    }

    public String getConventionSiege() {
        return conventionSiege;
    }

    public void setConventionSiege(String conventionSiege) {
        this.conventionSiege = conventionSiege;
    }

    public String getConventionTelephone() {
        return conventionTelephone;
    }

    public void setConventionTelephone(String conventionTelephone) {
        this.conventionTelephone = conventionTelephone;
    }

    public String getConventionStatut() {
        return conventionStatut;
    }

    public void setConventionStatut(String conventionStatut) {
        this.conventionStatut = conventionStatut;
    }

    public String getConventionBut() {
        return conventionBut;
    }

    public void setConventionBut(String conventionBut) {
        this.conventionBut = conventionBut;
    }

    public String getConventionActivite() {
        return conventionActivite;
    }

    public void setConventionActivite(String conventionActivite) {
        this.conventionActivite = conventionActivite;
    }

    public String getConventionLieu() {
        return conventionLieu;
    }

    public void setConventionLieu(String conventionLieu) {
        this.conventionLieu = conventionLieu;
    }

    public String getConventionAssureur() {
        return conventionAssureur;
    }

    public void setConventionAssureur(String conventionAssureur) {
        this.conventionAssureur = conventionAssureur;
    }

    public String getConventionPolice() {
        return conventionPolice;
    }

    public void setConventionPolice(String conventionPolice) {
        this.conventionPolice = conventionPolice;
    }

    public boolean isActive() {
        return active;
    }

    public void setActive(boolean active) {
        this.active = active;
    }

    public String getTrainingDays() {
        return trainingDays;
    }

    public void setTrainingDays(String trainingDays) {
        this.trainingDays = trainingDays;
    }

    public String getTrackAName() {
        return trackAName;
    }

    public void setTrackAName(String trackAName) {
        this.trackAName = trackAName;
    }

    public String getTrackADays() {
        return trackADays;
    }

    public void setTrackADays(String trackADays) {
        this.trackADays = trackADays;
    }

    public String getTrackBName() {
        return trackBName;
    }

    public void setTrackBName(String trackBName) {
        this.trackBName = trackBName;
    }

    public String getTrackBDays() {
        return trackBDays;
    }

    public void setTrackBDays(String trackBDays) {
        this.trackBDays = trackBDays;
    }

    public String getBlackBeltDays() {
        return blackBeltDays;
    }

    public void setBlackBeltDays(String blackBeltDays) {
        this.blackBeltDays = blackBeltDays;
    }

    public Integer getAbsenceThresholdWeeks() {
        return absenceThresholdWeeks;
    }

    public void setAbsenceThresholdWeeks(Integer absenceThresholdWeeks) {
        this.absenceThresholdWeeks = absenceThresholdWeeks;
    }

    public String getMutuelles() {
        return mutuelles;
    }

    public void setMutuelles(String mutuelles) {
        this.mutuelles = mutuelles;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }

    public List<TrainingGroup> getGroups() {
        return groups;
    }

    public void setGroups(List<TrainingGroup> groups) {
        this.groups = groups;
    }
}
