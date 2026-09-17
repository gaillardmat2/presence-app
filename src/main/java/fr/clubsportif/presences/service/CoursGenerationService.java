package fr.clubsportif.presences.service;

import fr.clubsportif.presences.domain.Belt;
import fr.clubsportif.presences.domain.BeltCategory;
import fr.clubsportif.presences.domain.Club;
import fr.clubsportif.presences.domain.CoursAttaque;
import fr.clubsportif.presences.domain.CoursCleFinale;
import fr.clubsportif.presences.domain.CoursLigne;
import fr.clubsportif.presences.domain.CoursSeance;
import fr.clubsportif.presences.domain.CoursTechnique;
import fr.clubsportif.presences.domain.TrainingGroup;
import fr.clubsportif.presences.repository.CoursSeanceRepository;
import fr.clubsportif.presences.repository.TrainingGroupRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.Month;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

/**
 * La fabrique des cours : elle transforme un catalogue en un calendrier.
 *
 * <h2>La regle, en une phrase</h2>
 * Une attaque par cours, commune a tout le groupe ; quatre defenses par
 * ceinture, prises a son niveau et en dessous ; une cle finale piochee quand la
 * defense en propose.
 *
 * <h2>Pourquoi le tirage est reproductible</h2>
 * Le choix des defenses est aleatoire, mais l'alea est <strong>seme</strong> sur
 * le groupe, la date et la ceinture. Deux consequences, et la seconde est la
 * vraie raison : regenerer deux fois de suite sans avoir rien change redonne le
 * meme calendrier — donc cliquer deux fois par megarde ne bouleverse pas le
 * trimestre — et un cours qu'on relit est exactement celui qu'on avait lu. Un
 * alea libre aurait fait du bouton « generer » une roulette, ce qu'aucun
 * moniteur n'aurait ose toucher deux fois.
 *
 * <p>La <em>variation</em> est ce qui casse cette reproductibilite quand on le
 * veut : un retour de cours l'incremente, et tout ce qui suit se rejoue
 * autrement. C'est le seul levier qui change un tirage, et il ne se tire jamais
 * tout seul.</p>
 *
 * <h2>Le passe ne se regenere jamais</h2>
 * Un cours qui a eu lieu est un fait. La generation ne touche qu'aux dates a
 * partir d'aujourd'hui, et laisse intacte toute seance portant un commentaire :
 * un retour ecrit se rapporte a un contenu precis, et reecrire ce contenu
 * rendrait le retour incomprehensible.
 */
@Service
public class CoursGenerationService {

    private static final Logger log = LoggerFactory.getLogger(CoursGenerationService.class);

    /** Quatre defenses par ceinture : c'est la demande du club, et elle tient un cours. */
    private static final int DEFENSES_PAR_NIVEAU = 4;

    private final CoursSeanceRepository seances;
    private final TrainingGroupRepository groupes;
    private final CoursCatalogueService catalogue;
    private final SessionCalendar calendrier;

    public CoursGenerationService(CoursSeanceRepository seances,
                                  TrainingGroupRepository groupes,
                                  CoursCatalogueService catalogue,
                                  SessionCalendar calendrier) {
        this.seances = seances;
        this.groupes = groupes;
        this.catalogue = catalogue;
        this.calendrier = calendrier;
    }

    /** Ce qu'une generation a produit, pour le dire a l'ecran. */
    public record Bilan(int seancesEcrites, int seancesConservees, List<String> avertissements) {

        public int getSeancesEcrites() {
            return seancesEcrites;
        }

        public List<String> getAvertissements() {
            return avertissements;
        }
    }

    /**
     * La fin de la saison en cours.
     *
     * <p>Le 30 juin, et celui qui vient : en septembre c'est le 30 juin suivant,
     * en mars c'est celui de l'annee en cours. Une saison sportive ne suit pas
     * l'annee civile, et generer « jusqu'au 30 juin » un 15 septembre aurait
     * rendu une liste vide.</p>
     */
    public static LocalDate finDeSaison(LocalDate reference) {
        int annee = reference.getMonthValue() >= Month.JULY.getValue()
                ? reference.getYear() + 1 : reference.getYear();
        return LocalDate.of(annee, Month.JUNE, 30);
    }

    // ---------------------------------------------------------- la generation

    /**
     * Genere les cours de tous les groupes actifs d'un club, jusqu'a la fin de
     * la saison.
     */
    @Transactional
    public Bilan genererLeClub(Club club) {
        int ecrites = 0;
        int conservees = 0;
        List<String> avertissements = new ArrayList<>();

        List<CoursTechnique> matiere = catalogue.techniquesActives(club);
        if (matiere.isEmpty()) {
            avertissements.add("Aucune technique active : encodez au moins une défense avant de générer.");
            return new Bilan(0, 0, avertissements);
        }

        for (TrainingGroup groupe : groupes.findByClubAndActiveTrueOrderByNameAsc(club)) {
            // La variation de CHAQUE groupe, et non zero. La passer a zero
            // ramenait les graines a leur valeur d'origine : un gerant qui
            // ajoutait une cle au catalogue et relancait la generation defaisait
            // en silence tous les retours ecrits par ses moniteurs.
            Bilan duGroupe = genererLeGroupe(groupe, matiere, variationDe(groupe));
            ecrites += duGroupe.seancesEcrites();
            conservees += duGroupe.seancesConservees();
            avertissements.addAll(duGroupe.avertissements());
        }
        return new Bilan(ecrites, conservees, dedoublonner(avertissements));
    }

    /**
     * Ecrit un retour sur une seance, puis refait les cours a venir du groupe.
     *
     * <h2>Pourquoi cette methode vit ici</h2>
     * Parce qu'elle doit etre transactionnelle et qu'elle est appelee depuis un
     * autre service. Une methode {@code @Transactional} appelee depuis sa propre
     * classe court-circuite le proxy de Spring : la transaction n'existe pas, et
     * rien ne le signale. L'ecriture du commentaire et la regeneration doivent
     * reussir ou echouer ensemble — un commentaire enregistre sans regeneration
     * laisserait le groupe avec une consigne que plus rien n'applique.
     */
    @Transactional
    public Bilan appliquerRetour(Long seanceId, String commentaire,
                                 CoursDirectives directives,
                                 fr.clubsportif.presences.domain.Monitor auteur) {
        CoursSeance seance = seances.findById(seanceId)
                .orElseThrow(() -> new org.springframework.web.server.ResponseStatusException(
                        org.springframework.http.HttpStatus.NOT_FOUND, "Cours introuvable"));
        TrainingGroup groupe = seance.getGroup();

        seance.setCommentaire(commentaire);
        seance.setCommentaireAt(java.time.Instant.now());
        seance.setCommentaireBy(auteur);
        seance.setConsigne(directives.enJson());
        seances.save(seance);

        // Le compteur monte a chaque retour valide, y compris lorsqu'on corrige
        // celui d'un cours deja commente : c'est ce qui garantit qu'une seconde
        // remarque sur la meme seance produit bien un tirage different.
        groupe.setCoursVariation(groupe.getCoursVariation() + 1);
        groupes.save(groupe);

        List<CoursTechnique> matiere = catalogue.techniquesActives(groupe.getClub());
        if (matiere.isEmpty()) {
            return new Bilan(0, 0, List.of("Aucune technique active : rien à régénérer."));
        }
        return genererLeGroupe(groupe, matiere, groupe.getCoursVariation());
    }

    private Bilan genererLeGroupe(TrainingGroup groupe, List<CoursTechnique> matiere, int variation) {
        LocalDate aujourdHui = LocalDate.now();
        LocalDate fin = finDeSaison(aujourdHui);
        List<String> avertissements = new ArrayList<>();

        List<CoursAttaque> repertoire = attaquesUtilisables(matiere);
        if (repertoire.isEmpty()) {
            return new Bilan(0, 0, List.of("Aucune attaque active ne porte de défense."));
        }

        CoursDirectives directives = consigneEnVigueur(groupe);

        List<LocalDate> dates = calendrier.entre(groupe, aujourdHui, fin);
        if (dates.isEmpty()) {
            // Dire pourquoi. Un bilan vide affichait « tous les cours existent
            // deja », l'exact contraire de ce qui se passe.
            return new Bilan(0, 0, List.of("Le groupe « " + groupe.getName()
                    + " » n'a aucun jour d'entraînement : aucun cours ne peut être généré."));
        }

        int ecrites = 0;
        int conservees = 0;
        int rang = 0;

        for (LocalDate date : dates) {
            CoursSeance existante = seances.findByGroupAndDate(groupe, date).orElse(null);
            if (existante != null && (existante.aUnCommentaire() || !date.isAfter(aujourdHui))) {
                // Deux cours qu'on ne reecrit pas. Celui qui porte un retour : il
                // a servi, et le retour se rapporte a son contenu. Et celui
                // d'aujourd'hui, une fois ecrit : le cours a peut-etre deja eu
                // lieu ce soir, et le moniteur qui ouvrira la page pour ecrire
                // son retour doit y retrouver ce qu'il a donne — pas ce qu'une
                // generation lancee a 21 h a mis a la place.
                conservees++;
                rang++;
                continue;
            }

            CoursAttaque attaque = repertoire.get(Math.floorMod(rang + variation, repertoire.size()));
            // Le contenu se compose AVANT de toucher a la seance : une
            // composition qui ne donne rien ne doit pas laisser derriere elle un
            // cours vide a la place de celui qui existait. C'est ce qui arrivait
            // quand une consigne ecartait tout, ou quand la rotation tombait sur
            // une attaque sans defense — la seance etait videe puis enregistree.
            Map<Belt, List<CoursTechnique>> contenu = new LinkedHashMap<>();
            for (Belt niveau : Belt.of(BeltCategory.ADULTE)) {
                List<CoursTechnique> choisies = choisir(matiere, attaque, niveau, groupe, date,
                        variation, directives);
                if (choisies.isEmpty()) {
                    avertissements.add("Aucune défense encodée pour « " + attaque.getNom()
                            + " » au niveau " + niveau.getLabel().toLowerCase(java.util.Locale.FRENCH)
                            + " ou en dessous.");
                    continue;
                }
                contenu.put(niveau, choisies);
            }
            if (contenu.isEmpty()) {
                avertissements.add("Le cours du " + date + " n'a pas pu être composé : "
                        + "aucune défense disponible. Le cours précédent est conservé.");
                rang++;
                continue;
            }

            CoursSeance seance = existante == null ? new CoursSeance() : existante;
            seance.setGroup(groupe);
            seance.setDate(date);
            seance.setAttaque(attaque);
            seance.setGeneratedAt(java.time.Instant.now());
            seance.getLignes().clear();

            for (Map.Entry<Belt, List<CoursTechnique>> bloc : contenu.entrySet()) {
                Belt niveau = bloc.getKey();
                List<CoursTechnique> choisies = bloc.getValue();
                // « ordre » et non « rang » : la variable de boucle du dessus
                // porte deja ce nom pour la rotation des attaques, et Java
                // refuse qu'une locale en masque une autre.
                int ordre = 1;
                for (CoursTechnique technique : choisies) {
                    CoursLigne ligne = new CoursLigne();
                    ligne.setSeance(seance);
                    ligne.setNiveau(niveau);
                    ligne.setRang(ordre++);
                    ligne.setTechnique(technique);
                    ligne.setCleFinale(piocherCle(technique, groupe, date, niveau, variation));
                    seance.getLignes().add(ligne);
                }
            }

            seances.save(seance);
            ecrites++;
            rang++;
        }

        log.info("Cours generes pour le groupe {} : {} seance(s) ecrite(s), {} conservee(s).",
                groupe.getName(), ecrites, conservees);
        return new Bilan(ecrites, conservees, dedoublonner(avertissements));
    }

    // ------------------------------------------------------------- le tirage

    /**
     * Les attaques exploitables, les mieux couvertes d'abord.
     *
     * <p>« Toutes les ceintures doivent etre representees » : une attaque qui ne
     * porte de defense que pour la marron laisserait cinq blocs vides. Les
     * classer par nombre de ceintures couvertes fait que la rotation commence
     * par celles qui tiennent un cours entier, et n'arrive aux plus pauvres que
     * si le calendrier est plus long que le repertoire.</p>
     */
    private List<CoursAttaque> attaquesUtilisables(List<CoursTechnique> matiere) {
        List<CoursAttaque> repertoire = new ArrayList<>(new LinkedHashSet<>(
                matiere.stream().map(CoursTechnique::getAttaque).filter(java.util.Objects::nonNull).toList()));
        repertoire.sort(Comparator
                .comparingInt((CoursAttaque a) -> -couverture(matiere, a))
                .thenComparing(CoursAttaque::getNom, String.CASE_INSENSITIVE_ORDER));
        return repertoire;
    }

    private int couverture(List<CoursTechnique> matiere, CoursAttaque attaque) {
        Set<Belt> niveaux = new HashSet<>();
        for (CoursTechnique technique : matiere) {
            if (technique.getAttaque() != null && technique.getAttaque().getId().equals(attaque.getId())) {
                niveaux.add(technique.getNiveau());
            }
        }
        return niveaux.size();
    }

    /**
     * Les quatre defenses d'une ceinture.
     *
     * <h2>L'ordre n'est pas celui du hasard seul</h2>
     * Ce qui est au niveau de la ceinture passe devant ce qui vient d'en
     * dessous : une ceinture bleue doit decouvrir avant de reviser, et l'inverse
     * donnerait un cours ou les plus hauts grades ne voient jamais rien de neuf.
     * Le hasard ne joue qu'a l'interieur de chaque rang — c'est lui qui evite
     * que la meme defense ouvre tous les cours du trimestre.
     */
    private List<CoursTechnique> choisir(List<CoursTechnique> matiere, CoursAttaque attaque, Belt niveau,
                                         TrainingGroup groupe, LocalDate date, int variation,
                                         CoursDirectives directives) {

        List<CoursTechnique> candidates = new ArrayList<>();
        for (CoursTechnique technique : matiere) {
            if (technique.getAttaque() == null || !technique.getAttaque().getId().equals(attaque.getId())) {
                continue;
            }
            if (technique.getNiveau() == null || !niveau.auMoins(technique.getNiveau())) {
                continue;
            }
            if (directives.evite(technique)) {
                continue;
            }
            candidates.add(technique);
        }
        if (candidates.isEmpty()) {
            return candidates;
        }

        // Semer avant de melanger : voir l'en-tete de classe. Le tri qui suit
        // est stable, l'ordre du melange survit donc a egalite de score — c'est
        // lui qui fait varier le cours d'une semaine a l'autre.
        java.util.Collections.shuffle(candidates,
                new Random(graine(groupe, date, niveau, variation)));

        candidates.sort(Comparator.comparingInt(t -> directives.priorite(t, niveau)));

        // Une copie, et non la vue rendue par subList : la vue garde une
        // reference sur toute la liste, et se casse si celle-ci bouge.
        return new ArrayList<>(candidates.subList(0, Math.min(DEFENSES_PAR_NIVEAU, candidates.size())));
    }

    /**
     * Une cle finale parmi celles que la defense admet, ou rien.
     *
     * <p>Semee comme le reste, et sur la ligne : le cours relu six mois plus
     * tard montre la cle qui a ete travaillee, pas une autre.</p>
     */
    private CoursCleFinale piocherCle(CoursTechnique technique, TrainingGroup groupe,
                                      LocalDate date, Belt niveau, int variation) {
        if (technique.getClesFinales() == null || technique.getClesFinales().isEmpty()) {
            return null;
        }
        List<CoursCleFinale> possibles = new ArrayList<>();
        for (CoursCleFinale cle : technique.getClesFinales()) {
            if (cle.isActif()) {
                possibles.add(cle);
            }
        }
        if (possibles.isEmpty()) {
            return null;
        }
        possibles.sort(Comparator.comparing(CoursCleFinale::getId));
        // Les identifiants de techniques saisies a la suite se suivent, et
        // « new Random(graine + 1) » tire presque toujours la meme valeur que
        // « new Random(graine) » : les quatre lignes d'une ceinture recevaient
        // donc la meme cle finale. Un melange multiplicatif casse cette
        // correlation sans rien coûter.
        long graine = graine(groupe, date, niveau, variation)
                ^ (technique.getId() * 0x9E3779B97F4A7C15L);
        return possibles.get(new Random(graine).nextInt(possibles.size()));
    }

    /**
     * La variation en vigueur pour un groupe.
     *
     * <p>Une valeur stockee, et non deduite. Deduite du nombre de cours
     * commentes, corriger deux fois le retour d'un meme cours ne changeait rien
     * — l'ecran annoncait « cours regeneres » et rendait le calendrier a
     * l'identique. Deduite de l'heure, relancer une generation sans avoir rien
     * dit aurait rebattu le trimestre.</p>
     */
    public int variationDe(TrainingGroup groupe) {
        return groupe.getCoursVariation();
    }

    private long graine(TrainingGroup groupe, LocalDate date, Belt niveau, int variation) {
        long base = groupe.getId() == null ? 0L : groupe.getId();
        return base * 1_000_003L
                + date.toEpochDay() * 131L
                + niveau.ordinal() * 17L
                + variation * 7_919L;
    }

    private List<String> dedoublonner(List<String> messages) {
        return new ArrayList<>(new LinkedHashSet<>(messages));
    }

    // --------------------------------------------------------- les consignes

    /**
     * La consigne en vigueur pour ce groupe : celle du dernier cours commente.
     *
     * <p>Une seule, et non leur somme. Empiler six mois de remarques produirait
     * une contrainte que plus personne ne comprend, et que personne n'a jamais
     * formulee telle quelle.</p>
     */
    private CoursDirectives consigneEnVigueur(TrainingGroup groupe) {
        for (CoursSeance seance : seances.retoursDuGroupe(groupe)) {
            CoursDirectives lues = CoursDirectives.lire(seance.getConsigne());
            if (lues != null) {
                return lues;
            }
        }
        return CoursDirectives.aucune();
    }
}
