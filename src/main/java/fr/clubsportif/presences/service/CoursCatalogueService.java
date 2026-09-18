package fr.clubsportif.presences.service;

import fr.clubsportif.presences.domain.Belt;
import fr.clubsportif.presences.domain.BeltCategory;
import fr.clubsportif.presences.domain.Club;
import fr.clubsportif.presences.domain.CoursAttaque;
import fr.clubsportif.presences.domain.CoursCleFinale;
import fr.clubsportif.presences.domain.CoursLigne;
import fr.clubsportif.presences.domain.CoursSeance;
import fr.clubsportif.presences.domain.CoursTechnique;
import fr.clubsportif.presences.domain.FamilleDefense;
import fr.clubsportif.presences.repository.CoursAttaqueRepository;
import fr.clubsportif.presences.repository.CoursCleFinaleRepository;
import fr.clubsportif.presences.repository.CoursLigneRepository;
import fr.clubsportif.presences.repository.CoursSeanceRepository;
import fr.clubsportif.presences.repository.CoursTechniqueRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Le catalogue technique d'un club : ses attaques, ses cles finales, ses
 * defenses.
 *
 * <h2>Retirer, et supprimer</h2>
 * Deux gestes, et ils ne disent pas la meme chose. <strong>Retirer</strong> sort
 * l'element du programme : il ne sera plus tire dans aucun cours, et reste
 * lisible partout ou il a deja servi. <strong>Supprimer</strong> l'efface. La
 * suppression est refusee des qu'un cours <em>deja donne</em> s'en sert :
 * l'effacer reecrirait le passe, et un cours de novembre montrerait une case
 * vide la ou une technique avait ete travaillee.
 *
 * <h2>Les cours a venir, eux, se refont</h2>
 * Dans les deux cas, les cours a venir qui s'appuyaient sur l'element sont
 * <strong>supprimes puis regeneres</strong>. C'est la demande du club, et elle
 * est juste : retirer une attaque du programme sans toucher au calendrier
 * laisserait le mardi suivant construit sur une attaque qui n'existe plus. Le
 * nombre de cours concernes est affiche <em>avant</em> le clic, pour que la
 * decision se prenne en connaissance de cause.
 */
@Service
public class CoursCatalogueService {

    private final CoursAttaqueRepository attaques;
    private final CoursCleFinaleRepository cles;
    private final CoursTechniqueRepository techniques;
    private final CoursSeanceRepository seances;
    private final CoursLigneRepository lignes;

    public CoursCatalogueService(CoursAttaqueRepository attaques,
                                 CoursCleFinaleRepository cles,
                                 CoursTechniqueRepository techniques,
                                 CoursSeanceRepository seances,
                                 CoursLigneRepository lignes) {
        this.attaques = attaques;
        this.cles = cles;
        this.techniques = techniques;
        this.seances = seances;
        this.lignes = lignes;
    }

    // ------------------------------------------------------------- lectures

    @Transactional(readOnly = true)
    public List<CoursAttaque> attaques(Club club) {
        return attaques.findByClubOrderByNomAsc(club);
    }

    @Transactional(readOnly = true)
    public List<CoursAttaque> attaquesActives(Club club) {
        return attaques.findByClubAndActifTrueOrderByNomAsc(club);
    }

    @Transactional(readOnly = true)
    public List<CoursCleFinale> cles(Club club) {
        return cles.findByClubOrderByNomAsc(club);
    }

    @Transactional(readOnly = true)
    public List<CoursCleFinale> clesActives(Club club) {
        return cles.findByClubAndActifTrueOrderByNomAsc(club);
    }

    /**
     * Le catalogue, dans l'ordre de la progression.
     *
     * <p>Le tri se fait ici et non en SQL : la ceinture est stockee sous son
     * nom, et un {@code order by} dessus donne l'ordre alphabetique — blanche,
     * bleue, jaune, marron, noire, orange, verte. Une colonne « Ceinture » qui
     * ment sur l'ordre de la progression est pire que pas de tri du tout.</p>
     */
    @Transactional(readOnly = true)
    public List<CoursTechnique> techniques(Club club) {
        List<CoursTechnique> tout = new ArrayList<>(techniques.duClub(club));
        tout.sort(java.util.Comparator
                .comparingInt((CoursTechnique t) -> t.getNiveau() == null ? 99 : t.getNiveau().getRank())
                .thenComparing(CoursTechnique::getNom, String.CASE_INSENSITIVE_ORDER));
        return tout;
    }

    /** Les techniques encore au programme, avec au moins une attaque active. */
    @Transactional(readOnly = true)
    public List<CoursTechnique> techniquesActives(Club club) {
        List<CoursTechnique> actives = new ArrayList<>();
        for (CoursTechnique technique : techniques.duClub(club)) {
            if (technique.isActif() && !technique.attaquesActives().isEmpty()) {
                actives.add(technique);
            }
        }
        return actives;
    }

    /** Assez de matiere pour generer ? Une seule technique suffit, le club l'a dit. */
    @Transactional(readOnly = true)
    public boolean pretAGenerer(Club club) {
        return !techniquesActives(club).isEmpty();
    }

    // ------------------------------------------------- ce que chaque ligne coute

    /**
     * Combien de cours s'appuient sur chaque element du catalogue.
     *
     * <p>Trois requetes groupees, et non une par ligne : un catalogue de cent
     * defenses aurait declenche cent comptages a l'ouverture de l'ecran.</p>
     */
    public record Usage(Map<Long, Long> attaquesAVenir, Map<Long, Long> attaquesPassees,
                        Map<Long, Long> techniquesAVenir, Map<Long, Long> techniquesPassees,
                        Map<Long, Long> clesAVenir, Map<Long, Long> clesPassees) {

        public long aVenirPourAttaque(Long id) {
            return attaquesAVenir.getOrDefault(id, 0L);
        }

        public long passesPourAttaque(Long id) {
            return attaquesPassees.getOrDefault(id, 0L);
        }

        public long aVenirPourTechnique(Long id) {
            return techniquesAVenir.getOrDefault(id, 0L);
        }

        public long passesPourTechnique(Long id) {
            return techniquesPassees.getOrDefault(id, 0L);
        }

        public long aVenirPourCle(Long id) {
            return clesAVenir.getOrDefault(id, 0L);
        }

        public long passesPourCle(Long id) {
            return clesPassees.getOrDefault(id, 0L);
        }
    }

    @Transactional(readOnly = true)
    public Usage usage(Club club) {
        LocalDate aujourdHui = LocalDate.now();
        return new Usage(
                compter(seances.coursParAttaqueDepuis(club.getId(), aujourdHui)),
                compter(seances.coursParAttaqueAvant(club.getId(), aujourdHui)),
                compter(lignes.coursParTechniqueDepuis(club.getId(), aujourdHui)),
                compter(lignes.coursParTechniqueAvant(club.getId(), aujourdHui)),
                compter(lignes.coursParCleDepuis(club.getId(), aujourdHui)),
                compter(lignes.coursParCleAvant(club.getId(), aujourdHui)));
    }

    /**
     * Les defenses qu'un retrait laisserait sans aucune attaque au programme.
     *
     * <p>Une defense sans attaque active n'entre dans aucun cours : elle sort du
     * programme sans rien afficher qui le dise. Le compte se fait donc
     * <em>avant</em> le geste, et entre dans le message.</p>
     */
    private int defensesQuiPerdraientLeurDerniereAttaque(CoursAttaque attaque) {
        int orphelines = 0;
        for (CoursTechnique technique : techniques.repondantA(attaque)) {
            if (!technique.isActif()) {
                continue;
            }
            List<CoursAttaque> restantes = technique.attaquesActives();
            if (restantes.size() == 1 && restantes.get(0).getId().equals(attaque.getId())) {
                orphelines++;
            }
        }
        return orphelines;
    }

    private static Map<Long, Long> compter(List<Object[]> lignes) {
        Map<Long, Long> comptes = new HashMap<>();
        for (Object[] ligne : lignes) {
            if (ligne.length >= 2 && ligne[0] != null && ligne[1] != null) {
                comptes.put(((Number) ligne[0]).longValue(), ((Number) ligne[1]).longValue());
            }
        }
        return comptes;
    }

    // -------------------------------------------------------------- ecriture

    @Transactional
    public CoursAttaque ajouterAttaque(Club club, String nom) {
        String propre = exigeNom(nom, "Le nom de l'attaque est obligatoire", 120);
        for (CoursAttaque existante : attaques.findByClubOrderByNomAsc(club)) {
            if (existante.getNom().equalsIgnoreCase(propre)) {
                // Reactiver plutot que refuser : « elle existe deja » sur une
                // attaque invisible parce que retiree est une impasse.
                existante.setActif(true);
                return attaques.save(existante);
            }
        }
        CoursAttaque attaque = new CoursAttaque();
        attaque.setClub(club);
        attaque.setNom(propre);
        return attaques.save(attaque);
    }

    @Transactional
    public CoursCleFinale ajouterCle(Club club, String nom) {
        String propre = exigeNom(nom, "Le nom de la clé finale est obligatoire", 120);
        for (CoursCleFinale existante : cles.findByClubOrderByNomAsc(club)) {
            if (existante.getNom().equalsIgnoreCase(propre)) {
                existante.setActif(true);
                return cles.save(existante);
            }
        }
        CoursCleFinale cle = new CoursCleFinale();
        cle.setClub(club);
        cle.setNom(propre);
        return cles.save(cle);
    }

    /**
     * Une defense, et tout ce a quoi elle repond.
     *
     * @param attaquesChoisies les attaques auxquelles elle repond ; au moins une
     * @param clesChoisies     les cles finales admises ; peut etre vide
     */
    @Transactional
    public CoursTechnique ajouterTechnique(Club club, List<Long> attaquesChoisies, String nom,
                                           FamilleDefense famille, Belt niveau,
                                           List<Long> clesChoisies) {
        Set<CoursAttaque> retenues = attaquesDuClub(club, attaquesChoisies);
        if (retenues.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Choisissez au moins une attaque : une défense qui ne répond à rien "
                            + "n'entre dans aucun cours");
        }
        String propre = exigeNom(nom, "Le nom de la défense est obligatoire", 160);
        if (niveau == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "La ceinture est obligatoire : sans elle, la technique n'entre dans aucun cours");
        }
        // Le module Cours travaille sur le cursus adulte. Une ceinture enfant
        // serait acceptee par la base et ne sortirait dans AUCUN cours : les
        // rangs ne se comparent pas entre cursus, donc la technique existerait
        // au catalogue sans jamais etre enseignee, et rien ne le dirait.
        if (niveau.getCategory() != BeltCategory.ADULTE) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Le programme technique suit le cursus adulte : choisissez une de ses ceintures");
        }

        CoursTechnique technique = new CoursTechnique();
        technique.setClub(club);
        technique.setAttaques(retenues);
        technique.setNom(propre);
        technique.setFamille(famille == null ? FamilleDefense.AUTRE : famille);
        technique.setNiveau(niveau);
        technique.setClesFinales(clesDuClub(club, clesChoisies));
        return techniques.save(technique);
    }

    // ------------------------------------------------- retirer et supprimer

    /**
     * Ce qu'une operation a emporte, et ce qu'elle oblige a refaire.
     *
     * @param coursLiberes le nombre de cours a venir effaces, donc a recomposer
     * @param regenerer    vrai des que le catalogue a change. Remettre un
     *                     element au programme n'efface aucun cours mais change
     *                     le tirage des suivants : sans ce drapeau, l'element
     *                     remis n'entrait dans aucun cours jusqu'a ce que
     *                     quelqu'un relance une generation a la main — et
     *                     l'ecran affirmait le contraire.
     */
    public record Effet(int coursLiberes, boolean regenerer, String message) {

        public int getCoursLiberes() {
            return coursLiberes;
        }

        public boolean isRegenerer() {
            return regenerer;
        }
    }

    @Transactional
    public Effet retirerAttaque(Club club, Long id) {
        CoursAttaque attaque = attaqueDuClub(club, id);
        int orphelines = defensesQuiPerdraientLeurDerniereAttaque(attaque);
        attaque.setActif(false);
        attaques.save(attaque);
        return new Effet(libererLesCoursDeLAttaque(attaque), true,
                "Attaque retirée du programme." + mentionOrphelines(orphelines));
    }

    @Transactional
    public Effet remettreAttaque(Club club, Long id) {
        CoursAttaque attaque = attaqueDuClub(club, id);
        attaque.setActif(true);
        attaques.save(attaque);
        return new Effet(0, true, "Attaque remise au programme.");
    }

    @Transactional
    public Effet supprimerAttaque(Club club, Long id) {
        CoursAttaque attaque = attaqueDuClub(club, id);
        long passes = compter(seances.coursParAttaqueAvant(club.getId(), LocalDate.now()))
                .getOrDefault(id, 0L);
        if (passes > 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    passes + " cours déjà donnés sont bâtis sur cette attaque : la supprimer "
                            + "effacerait ce qui y a été travaillé. Retirez-la du programme.");
        }
        int orphelines = defensesQuiPerdraientLeurDerniereAttaque(attaque);
        int liberes = effacerOuRefuser(seances.aVenirPourAttaque(attaque.getId(), LocalDate.now()),
                "cette attaque");
        // Detacher AVANT d'effacer. La base ferait tomber les lignes de liaison
        // toute seule (V40, on delete cascade), mais Hibernate ne le saurait
        // pas : les defenses sont deja chargees en memoire, leur ensemble
        // d'attaques est immediat, et la generation qui suit — dans la meme
        // requete, donc le meme contexte de persistance — reconstruisait un
        // repertoire contenant l'attaque supprimee, puis l'inscrivait sur les
        // nouvelles seances. La cle etrangere sautait apres que la suppression
        // avait ete validee : les cours effaces ne revenaient jamais.
        for (CoursTechnique technique : techniques.repondantA(attaque)) {
            technique.getAttaques().removeIf(a -> a.getId().equals(attaque.getId()));
            techniques.save(technique);
        }
        attaques.delete(attaque);
        return new Effet(liberes, true, "Attaque supprimée." + mentionOrphelines(orphelines));
    }

    @Transactional
    public Effet retirerTechnique(Club club, Long id) {
        CoursTechnique technique = techniqueDuClub(club, id);
        technique.setActif(false);
        techniques.save(technique);
        return new Effet(libererLesCoursDeLaTechnique(technique), true,
                "Défense retirée du programme.");
    }

    @Transactional
    public Effet remettreTechnique(Club club, Long id) {
        CoursTechnique technique = techniqueDuClub(club, id);
        technique.setActif(true);
        techniques.save(technique);
        return new Effet(0, true, "Défense remise au programme.");
    }

    @Transactional
    public Effet supprimerTechnique(Club club, Long id) {
        CoursTechnique technique = techniqueDuClub(club, id);
        long passes = compter(lignes.coursParTechniqueAvant(club.getId(), LocalDate.now()))
                .getOrDefault(id, 0L);
        if (passes > 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    passes + " cours déjà donnés contiennent cette défense : la supprimer "
                            + "effacerait ce qui y a été travaillé. Retirez-la du programme.");
        }
        int liberes = effacerOuRefuser(seancesDeLaTechnique(technique), "cette défense");
        // La defense porte elle-meme ses deux ensembles : Hibernate efface donc
        // ses lignes de liaison en la supprimant, sans qu'on ait a les detacher.
        techniques.delete(technique);
        return new Effet(liberes, true, "Défense supprimée.");
    }

    @Transactional
    public Effet retirerCle(Club club, Long id) {
        CoursCleFinale cle = cleDuClub(club, id);
        cle.setActif(false);
        cles.save(cle);
        return new Effet(libererLesCoursDeLaCle(cle), true, "Clé finale retirée du programme.");
    }

    @Transactional
    public Effet remettreCle(Club club, Long id) {
        CoursCleFinale cle = cleDuClub(club, id);
        cle.setActif(true);
        cles.save(cle);
        return new Effet(0, true, "Clé finale remise au programme.");
    }

    @Transactional
    public Effet supprimerCle(Club club, Long id) {
        CoursCleFinale cle = cleDuClub(club, id);
        long passes = compter(lignes.coursParCleAvant(club.getId(), LocalDate.now()))
                .getOrDefault(id, 0L);
        if (passes > 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    passes + " cours déjà donnés citent cette clé finale : la supprimer "
                            + "effacerait ce qui y a été travaillé. Retirez-la du programme.");
        }
        int liberes = effacerOuRefuser(seancesDeLaCle(cle), "cette clé finale");
        // Meme raison que pour l'attaque : la defense est proprietaire du lien,
        // et c'est elle qu'Hibernate garde en memoire.
        for (CoursTechnique technique : techniques.admettant(cle)) {
            technique.getClesFinales().removeIf(c -> c.getId().equals(cle.getId()));
            techniques.save(technique);
        }
        cles.delete(cle);
        return new Effet(liberes, true, "Clé finale supprimée.");
    }

    private static String mentionOrphelines(int orphelines) {
        if (orphelines <= 0) {
            return "";
        }
        return orphelines == 1
                ? " Une défense n'a plus aucune attaque au programme : elle n'entrera dans aucun cours."
                : " " + orphelines + " défenses n'ont plus aucune attaque au programme : elles "
                        + "n'entreront dans aucun cours.";
    }

    // ----------------------------------------------- liberer les cours a venir

    /**
     * Supprime les cours a venir qui s'appuient sur cet element.
     *
     * <h2>Supprimer plutot que rapiecer</h2>
     * On pourrait retirer la seule ligne fautive et laisser le reste du cours en
     * place. Ce serait pire : le cours se retrouverait a trois defenses pour une
     * ceinture et quatre pour les autres, sans que rien ne l'explique. Le cours
     * est donc efface, et la generation qui suit le refait entier — c'est elle
     * qui sait composer un cours complet.
     *
     * <p>Un cours portant un retour n'est jamais touche : il a servi, et le
     * retour se rapporte a son contenu. Il n'y en a pas parmi les cours a venir
     * dans le cas normal, l'ecran de retour etant ferme sur une seance future.</p>
     *
     * @return le nombre de cours effaces, donc a regenerer
     */
    private int libererLesCoursDeLAttaque(CoursAttaque attaque) {
        return effacer(seances.aVenirPourAttaque(attaque.getId(), LocalDate.now()));
    }

    private int libererLesCoursDeLaTechnique(CoursTechnique technique) {
        return effacer(seancesDeLaTechnique(technique));
    }

    private int libererLesCoursDeLaCle(CoursCleFinale cle) {
        return effacer(seancesDeLaCle(cle));
    }

    /** Les cours a venir ou cette defense figure, chacun une seule fois. */
    private List<CoursSeance> seancesDeLaTechnique(CoursTechnique technique) {
        Set<CoursSeance> touchees = new LinkedHashSet<>();
        for (CoursLigne ligne : lignes.aVenirPourTechnique(technique.getId(), LocalDate.now())) {
            touchees.add(ligne.getSeance());
        }
        return new ArrayList<>(touchees);
    }

    /** Les cours a venir ou cette cle finale figure, chacun une seule fois. */
    private List<CoursSeance> seancesDeLaCle(CoursCleFinale cle) {
        Set<CoursSeance> touchees = new LinkedHashSet<>();
        for (CoursLigne ligne : lignes.aVenirPourCle(cle.getId(), LocalDate.now())) {
            touchees.add(ligne.getSeance());
        }
        return new ArrayList<>(touchees);
    }

    private int effacer(List<CoursSeance> aEffacer) {
        int effaces = 0;
        for (CoursSeance seance : aEffacer) {
            if (seance == null || seance.aUnCommentaire()) {
                continue;
            }
            seances.delete(seance);
            effaces++;
        }
        return effaces;
    }

    /**
     * Le meme effacement, mais qui refuse plutot que de laisser un cours en
     * arriere.
     *
     * <h2>Pourquoi une variante</h2>
     * « Retirer » tolere un cours a venir deja commente : il garde l'element,
     * simplement inactif, et rien ne casse. « Supprimer » ne le peut pas — le
     * cours conserve garderait une reference vers une ligne effacee, et c'est la
     * base qui refuserait, par une erreur 500 apres que les autres cours ont
     * deja disparu. Mieux vaut refuser avant, et le dire.
     *
     * <p>Le cas ne se produit pas par l'ecran, qui interdit de commenter un
     * cours a venir. Il reste atteignable par une donnee ancienne, et c'est
     * exactement le genre de cas ou une contrainte saute un dimanche soir.</p>
     */
    private int effacerOuRefuser(List<CoursSeance> aEffacer, String quoi) {
        for (CoursSeance seance : aEffacer) {
            if (seance != null && seance.aUnCommentaire()) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "Un cours à venir porte déjà un retour et s'appuie sur " + quoi
                                + ". Retirez l'élément du programme plutôt que de le supprimer.");
            }
        }
        return effacer(aEffacer);
    }

    // --------------------------------------------------------------- outils

    private CoursAttaque attaqueDuClub(Club club, Long id) {
        if (id == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Choisissez une attaque");
        }
        CoursAttaque attaque = attaques.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Attaque introuvable"));
        exigeMemeClub(club, attaque.getClub());
        return attaque;
    }

    private CoursCleFinale cleDuClub(Club club, Long id) {
        CoursCleFinale cle = cles.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Clé finale introuvable"));
        exigeMemeClub(club, cle.getClub());
        return cle;
    }

    private CoursTechnique techniqueDuClub(Club club, Long id) {
        CoursTechnique technique = techniques.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Technique introuvable"));
        exigeMemeClub(club, technique.getClub());
        return technique;
    }

    private Set<CoursAttaque> attaquesDuClub(Club club, List<Long> ids) {
        Set<CoursAttaque> retenues = new LinkedHashSet<>();
        if (ids == null) {
            return retenues;
        }
        List<CoursAttaque> duClub = attaques.findByClubOrderByNomAsc(club);
        for (Long id : ids) {
            if (id == null) {
                continue;
            }
            for (CoursAttaque attaque : duClub) {
                if (attaque.getId().equals(id)) {
                    retenues.add(attaque);
                }
            }
        }
        return retenues;
    }

    private Set<CoursCleFinale> clesDuClub(Club club, List<Long> ids) {
        Set<CoursCleFinale> retenues = new LinkedHashSet<>();
        if (ids == null) {
            return retenues;
        }
        List<CoursCleFinale> duClub = cles.findByClubOrderByNomAsc(club);
        for (Long id : ids) {
            if (id == null) {
                continue;
            }
            for (CoursCleFinale cle : duClub) {
                if (cle.getId().equals(id)) {
                    retenues.add(cle);
                }
            }
        }
        return retenues;
    }

    /**
     * Le club porte est verifie a chaque ecriture, en plus du garde a l'entree
     * du controleur. Ce n'est pas redondant : l'identifiant vient d'un
     * formulaire, et rien n'empeche de poster celui d'un autre club.
     */
    private void exigeMemeClub(Club club, Club porte) {
        if (club == null || porte == null || !club.getId().equals(porte.getId())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Cet élément appartient à un autre club");
        }
    }

    private String exigeNom(String nom, String message, int max) {
        String propre = nom == null ? "" : nom.trim();
        if (propre.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
        }
        if (propre.length() > max) {
            propre = propre.substring(0, max);
        }
        return propre;
    }
}
