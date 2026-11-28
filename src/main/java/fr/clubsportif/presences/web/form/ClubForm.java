package fr.clubsportif.presences.web.form;

import fr.clubsportif.presences.domain.Club;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;

public class ClubForm {

    private Long id;

    @NotBlank(message = "Le nom du club est obligatoire")
    private String name;

    private String city;

    @Email(message = "Adresse e-mail invalide")
    private String contactEmail;

    /** Le numero d'entreprise (BCE) de l'association, repris sur les comptes. */
    private String numeroEntreprise;

    /** Laisser vide pour utiliser le seuil systeme. */
    @Min(value = 1, message = "Le seuil doit valoir au moins 1")
    private Integer absenceThresholdWeeks;

    /** Le compte du club : il identifie les extraits bancaires qui le concernent. */
    private String iban;

    private String bankName;

    /**
     * Les mutualites que ce club rencontre, une par ligne.
     *
     * <p>Elles servent a reconnaitre un versement de cotisation dans un extrait
     * bancaire. Aucune n'est jamais rattachee a une personne : l'affiliation a
     * une mutualite est une donnee de sante, et ne figure sur aucune fiche.</p>
     */
    private String mutuelles;

    private boolean active = true;

    /** Jours ou le club tient cours, choisis a la creation. */
    private java.util.List<String> days = new java.util.ArrayList<>();

    /** Premier groupe de jours : son nom, et les jours qu'il couvre. */
    private String trackAName;
    private java.util.List<String> trackADays = new java.util.ArrayList<>();

    private String trackBName;
    private java.util.List<String> trackBDays = new java.util.ArrayList<>();

    /** Jours ou encadrer suppose la ceinture noire. Vide : aucune restriction. */
    private java.util.List<String> blackBeltDays = new java.util.ArrayList<>();

    public java.util.Set<java.time.DayOfWeek> blackBeltAsSet() {
        return enJours(blackBeltDays);
    }

    /**
     * Les sept jours proposes sur la fiche club — lui seul les voit tous, les
     * autres ecrans se limitent aux jours ouverts par le club.
     *
     * <p>C'est une propriete du formulaire et non un {@code T(TrainingDays)} dans
     * le gabarit, et c'est une lecon payee en production : les arguments d'un
     * appel de fragment sont evalues dans un contexte restreint par Spring
     * Security, ou l'acces aux classes statiques est interdit. La fiche club
     * repondait 500 — « access to static classes is forbidden » — la ou la meme
     * expression passe sans probleme dans un {@code th:text} ordinaire.</p>
     */
    public java.util.List<java.time.DayOfWeek> getAllDays() {
        return fr.clubsportif.presences.domain.TrainingDays.ALLOWED;
    }

    public java.util.Set<java.time.DayOfWeek> daysAsSet() {
        return enJours(days);
    }

    public java.util.Set<java.time.DayOfWeek> trackAAsSet() {
        return enJours(trackADays);
    }

    public java.util.Set<java.time.DayOfWeek> trackBAsSet() {
        return enJours(trackBDays);
    }

    private java.util.Set<java.time.DayOfWeek> enJours(java.util.List<String> noms) {
        java.util.Set<java.time.DayOfWeek> jours = new java.util.LinkedHashSet<>();
        for (String nom : noms) {
            for (java.time.DayOfWeek jour : fr.clubsportif.presences.domain.TrainingDays.ALLOWED) {
                if (jour.name().equals(nom)) {
                    jours.add(jour);
                }
            }
        }
        return jours;
    }

    private static java.util.List<String> nomsDe(java.util.Set<java.time.DayOfWeek> jours) {
        return new java.util.ArrayList<>(jours.stream().map(Enum::name).toList());
    }

    public static ClubForm of(Club club) {
        ClubForm form = new ClubForm();
        form.setId(club.getId());
        form.setName(club.getName());
        form.setCity(club.getCity());
        form.setContactEmail(club.getContactEmail());
        form.setNumeroEntreprise(club.getNumeroEntreprise());
        form.setIban(club.getIban());
        form.setBankName(club.getBankName());
        form.setMutuelles(club.getMutuelles());
        form.setAbsenceThresholdWeeks(club.getAbsenceThresholdWeeks());
        form.setActive(club.isActive());
        form.setDays(nomsDe(club.getDays()));
        form.setTrackAName(club.getTrackAName());
        form.setTrackADays(nomsDe(club.getTrackADaysSet()));
        form.setTrackBName(club.getTrackBName());
        form.setTrackBDays(nomsDe(club.getTrackBDaysSet()));
        form.setBlackBeltDays(nomsDe(club.getBlackBeltDaysSet()));
        return form;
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

    public Integer getAbsenceThresholdWeeks() {
        return absenceThresholdWeeks;
    }

    public void setAbsenceThresholdWeeks(Integer absenceThresholdWeeks) {
        this.absenceThresholdWeeks = absenceThresholdWeeks;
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

    public String getMutuelles() {
        return mutuelles;
    }

    public void setMutuelles(String mutuelles) {
        this.mutuelles = mutuelles;
    }

    public boolean isActive() {
        return active;
    }

    public void setActive(boolean active) {
        this.active = active;
    }

    public java.util.List<String> getDays() {
        return days;
    }

    public void setDays(java.util.List<String> days) {
        this.days = days;
    }

    public String getTrackAName() {
        return trackAName;
    }

    public void setTrackAName(String trackAName) {
        this.trackAName = trackAName;
    }

    public java.util.List<String> getTrackADays() {
        return trackADays;
    }

    public void setTrackADays(java.util.List<String> trackADays) {
        this.trackADays = trackADays;
    }

    public String getTrackBName() {
        return trackBName;
    }

    public void setTrackBName(String trackBName) {
        this.trackBName = trackBName;
    }

    public java.util.List<String> getTrackBDays() {
        return trackBDays;
    }

    public void setTrackBDays(java.util.List<String> trackBDays) {
        this.trackBDays = trackBDays;
    }

    public java.util.List<String> getBlackBeltDays() {
        return blackBeltDays;
    }

    public void setBlackBeltDays(java.util.List<String> blackBeltDays) {
        this.blackBeltDays = blackBeltDays;
    }
}
