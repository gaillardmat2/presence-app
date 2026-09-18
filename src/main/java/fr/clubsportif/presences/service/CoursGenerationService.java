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
    public Bilan genererLeClub(Club club, CoursAffinites affinites) {
        return generer(club, affinites, LocalDate.now(), finDeSaison(LocalDate.now()));
    }

    /**
     * Genere une seule semaine, du lundi au dimanche.
     *
     * <h2>Pourquoi cette granularite existe</h2>
     * Une saison entiere se regenere d'un bloc, ce qui est commode en septembre
     * et brutal en fevrier : corriger le cours de mardi prochain ne devrait pas
     * rebattre les quatre mois qui suivent. La semaine est l'unite ou un retour
     * de cours produit un effet qu'on peut relire le lendemain — et c'est
     * exactement pour cela que le club l'a demandee.
     */
    @Transactional
    public Bilan genererLaSemaine(Club club, LocalDate lundi, CoursAffinites affinites) {
        LocalDate debut = lundi.with(java.time.temporal.TemporalAdjusters.previousOrSame(
                java.time.DayOfWeek.MONDAY));
        // Bornee a la saison, comme la generation complete : une adresse forgee
        // avec un lundi de mars 2029 ne doit pas ecrire des cours hors saison
        // que rien, ensuite, ne viendrait relire.
        LocalDate fin = debut.plusDays(6);
        LocalDate juin = finDeSaison(LocalDate.now());
        return generer(club, affinites, debut, fin.isAfter(juin) ? juin : fin);
    }

    private Bilan generer(Club club, CoursAffinites affinites, LocalDate debut, LocalDate fin) {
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
            Bilan duGroupe = genererLeGroupe(groupe, matiere, variationDe(groupe),
                    affinites == null ? CoursAffinites.aucune() : affinites, debut, fin);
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
                                 fr.clubsportif.presences.domain.Monitor auteur,
                                 CoursAffinites affinites) {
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
        return genererLeGroupe(groupe, matiere, groupe.getCoursVariation(),
                affinites == null ? CoursAffinites.aucune() : affinites,
                LocalDate.now(), finDeSaison(LocalDate.now()));
    }

    private Bilan genererLeGroupe(TrainingGroup groupe, List<CoursTechnique> matiere, int variation,
                                  CoursAffinites affinites, LocalDate depuis, LocalDate fin) {
        LocalDate aujourdHui = LocalDate.now();
        // Jamais avant aujourd'hui, quelle que soit la borne demandee : generer
        // « la semaine affichee » sur une semaine passee ne doit pas reecrire
        // des cours deja donnes.
        LocalDate debut = depuis.isBefore(aujourdHui) ? aujourdHui : depuis;
        List<String> avertissements = new ArrayList<>();

        List<CoursAttaque> repertoire = attaquesUtilisables(matiere);
        if (repertoire.isEmpty()) {
            return new Bilan(0, 0, List.of("Aucune attaque active ne porte de défense."));
        }

        CoursDirectives directives = consigneEnVigueur(groupe);

        List<LocalDate> dates = calendrier.entre(groupe, debut, fin);
        if (dates.isEmpty()) {
            // Dire pourquoi. Un bilan vide affichait « tous les cours existent
            // deja », l'exact contraire de ce qui se passe.
            // Un groupe sans jour d'entrainement le dit ; une semaine sans
            // seance pour ce groupe-la, non : c'est le cas normal d'un groupe du
            // mardi quand on regenere une semaine ou il n'a pas cours.
            return new Bilan(0, 0, groupe.getDays().isEmpty()
                    ? List.of("Le groupe « " + groupe.getName()
                            + " » n'a aucun jour d'entraînement : aucun cours ne peut être généré.")
                    : List.of());
        }

        // Le rang de rotation se lit sur la SAISON, et non sur le lot en cours
        // de generation. Compte a partir de zero a chaque appel, il valait
        // toujours zero pour un groupe qui n'a cours qu'un jour par semaine :
        // « generer cette semaine » redonnait alors la meme attaque toutes les
        // semaines, et une semaine regeneree sortait du pas du reste de la
        // saison. L'index d'une date parmi les seances de la saison, lui, ne
        // depend pas de la fenetre demandee.
        Map<LocalDate, Integer> rangs = rangsDeLaSaison(groupe, fin);

        // Les seances existantes en une requete, lignes comprises : la boucle en
        // faisait deux par date, soit un millier pour un club sur une saison.
        Map<LocalDate, CoursSeance> existantes = new LinkedHashMap<>();
        for (CoursSeance seance : seances.avecLignesEntre(groupe, debut, fin)) {
            existantes.putIfAbsent(seance.getDate(), seance);
        }

        int ecrites = 0;
        int conservees = 0;

        for (LocalDate date : dates) {
            int rang = rangs.getOrDefault(date, 0);
            CoursSeance existante = existantes.get(date);
            if (existante != null && (existante.aUnCommentaire() || !date.isAfter(aujourdHui))) {
                // Deux cours qu'on ne reecrit pas. Celui qui porte un retour : il
                // a servi, et le retour se rapporte a son contenu. Et celui
                // d'aujourd'hui, une fois ecrit : le cours a peut-etre deja eu
                // lieu ce soir, et le moniteur qui ouvrira la page pour ecrire
                // son retour doit y retrouver ce qu'il a donne — pas ce qu'une
                // generation lancee a 21 h a mis a la place.
                conservees++;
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
                        variation, directives, affinites);
                if (choisies.isEmpty()) {
                    avertissements.add("Aucune défense encodée pour « " + attaque.getNom()
                            + " » au niveau " + niveau.getLabel().toLowerCase(java.util.Locale.FRENCH)
                            + " ou en dessous.");
                    continue;
                }
                if (choisies.size() < DEFENSES_PAR_NIVEAU) {
                    // Un bloc incomplet passait sans un mot : le cours affichait
                    // deux defenses pour la blanche et quatre pour les autres,
                    // et rien a l'ecran ne disait que le catalogue etait mince a
                    // cet endroit-la. C'est pourtant la seule chose a faire —
                    // encoder une defense de plus.
                    avertissements.add("Seulement " + choisies.size() + " défense(s) pour « "
                            + attaque.getNom() + " » en "
                            + niveau.getLabel().toLowerCase(java.util.Locale.FRENCH)
                            + " : il en faut " + DEFENSES_PAR_NIVEAU + " pour un cours complet.");
                }
                contenu.put(niveau, choisies);
            }
            if (contenu.isEmpty()) {
                avertissements.add("Le cours du " + date + " n'a pas pu être composé : "
                        + "aucune défense ne répond à « " + attaque.getNom() + " ».");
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
        // Une defense repond a plusieurs attaques : le repertoire est l'union de
        // celles que le catalogue cite, et non plus une colonne par defense.
        Set<CoursAttaque> citees = new LinkedHashSet<>();
        for (CoursTechnique technique : matiere) {
            citees.addAll(technique.attaquesActives());
        }
        // Les couvertures d'abord, le tri ensuite. Calculee dans le
        // comparateur, chacune l'etait autant de fois que l'attaque etait
        // comparee, et chaque calcul parcourt tout le catalogue.
        Map<Long, Integer> couvertures = new LinkedHashMap<>();
        for (CoursAttaque attaque : citees) {
            couvertures.put(attaque.getId(), couverture(matiere, attaque));
        }
        List<CoursAttaque> repertoire = new ArrayList<>(citees);
        repertoire.sort(Comparator
                .comparingInt((CoursAttaque a) -> -couvertures.getOrDefault(a.getId(), 0))
                .thenComparing(CoursAttaque::getNom, String.CASE_INSENSITIVE_ORDER));
        return repertoire;
    }

    /**
     * Le rang de chaque seance du groupe dans la saison.
     *
     * <h2>Pourquoi il se compte depuis le 1er juillet</h2>
     * Parce que la rotation des attaques doit donner la meme attaque a une date
     * donnee, qu'on genere la saison entiere en septembre ou cette seule
     * semaine-la en fevrier. Un compteur qui repart de zero a chaque appel liait
     * l'attaque a la <em>fenetre demandee</em> : un groupe du mardi recevait
     * indefiniment la meme, et regenerer une semaine desalignait tout ce qui
     * suivait.
     */
    private Map<LocalDate, Integer> rangsDeLaSaison(TrainingGroup groupe, LocalDate fin) {
        LocalDate departSaison = finDeSaison(fin).minusYears(1).plusDays(1);
        Map<LocalDate, Integer> rangs = new LinkedHashMap<>();
        int rang = 0;
        for (LocalDate date : calendrier.entre(groupe, departSaison, fin)) {
            rangs.put(date, rang++);
        }
        return rangs;
    }

    private int couverture(List<CoursTechnique> matiere, CoursAttaque attaque) {
        Set<Belt> niveaux = new HashSet<>();
        for (CoursTechnique technique : matiere) {
            if (technique.repondA(attaque)) {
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
                                         CoursDirectives directives, CoursAffinites affinites) {

        List<CoursTechnique> candidates = new ArrayList<>();
        for (CoursTechnique technique : matiere) {
            // L'attaque est commune a tout le cours : seules les defenses qui
            // lui repondent entrent en lice. C'est la regle du club, et c'est
            // elle qui fait qu'un cours se travaille a deux sur le meme depart.
            if (!technique.repondA(attaque)) {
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

        // Semer avant de melanger : voir l'en-tete de classe. Ce qui suit est
        // un choix glouton et stable, l'ordre du melange survit donc a egalite
        // de score — c'est lui qui fait varier le cours d'une semaine a l'autre.
        java.util.Collections.shuffle(candidates,
                new Random(graine(groupe, date, niveau, variation)));

        List<CoursTechnique> retenues = new ArrayList<>();
        List<Long> deja = new ArrayList<>();
        List<CoursTechnique> restantes = new ArrayList<>(candidates);

        while (retenues.size() < DEFENSES_PAR_NIVEAU && !restantes.isEmpty()) {
            CoursTechnique meilleure = null;
            int meilleurScore = Integer.MIN_VALUE;
            for (CoursTechnique candidate : restantes) {
                int score = valeur(candidate, niveau, retenues, deja, directives, affinites);
                // « > » et non « >= » : a egalite, la premiere gagne, et la
                // premiere est celle que le melange a placee devant.
                if (score > meilleurScore) {
                    meilleurScore = score;
                    meilleure = candidate;
                }
            }
            retenues.add(meilleure);
            deja.add(meilleure.getId());
            restantes.remove(meilleure);
        }
        return retenues;
    }

    /**
     * Ce que vaut l'ajout de cette defense au cours en train de se composer.
     *
     * <h2>Trois choses, et leur poids</h2>
     * Le niveau et les consignes d'abord, par {@link CoursDirectives#priorite} :
     * une ceinture doit decouvrir avant de reviser, et un retour de cours passe
     * devant tout le reste. L'<strong>accord</strong> ensuite — ce que
     * l'assistant dit de la compatibilite avec ce qui est deja retenu. La
     * <strong>repetition de famille</strong> enfin : quatre projections
     * d'affilee font un cours desequilibre, et cette regle-la n'a besoin
     * d'aucune analyse pour s'appliquer.
     *
     * <p>C'est cette derniere qui tient tout seule quand il n'y a pas de cle
     * d'API : sans affinites, le cours reste varie, il l'est seulement moins
     * finement.</p>
     */
    private int valeur(CoursTechnique candidate, Belt niveau, List<CoursTechnique> retenues,
                       List<Long> deja, CoursDirectives directives, CoursAffinites affinites) {
        int score = -directives.priorite(candidate, niveau) * 3;
        score += affinites.accord(candidate.getId(), deja) * 2;
        for (CoursTechnique retenue : retenues) {
            if (retenue.getFamille() != null && retenue.getFamille() == candidate.getFamille()) {
                score -= 2;
            }
        }
        return score;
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
