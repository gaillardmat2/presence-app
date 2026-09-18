package fr.clubsportif.presences.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Quelles defenses se tiennent ensemble dans un meme cours.
 *
 * <h2>Deux listes, et rien de plus</h2>
 * Des <strong>ensembles</strong> de defenses qui vont bien ensemble, et des
 * <strong>paires</strong> a ne pas mettre dans le meme cours. C'est tout ce que
 * la generation sait exploiter, donc tout ce qu'on demande a l'assistant. Une
 * structure plus riche serait une structure dont personne ne pourrait verifier
 * le contenu.
 *
 * <h2>Ce sont des preferences, pas des interdits</h2>
 * La generation privilegie un ensemble et espace une paire — elle ne refuse
 * rien. Traiter une incompatibilite comme un interdit viderait le cours d'une
 * ceinture qui n'a que ces deux defenses au programme, et un cours vide est un
 * plus mauvais resultat qu'un cours imparfait.
 *
 * <h2>Tolerante a l'absence</h2>
 * Pas de cle d'API, analyse jamais faite, JSON illisible : l'objet
 * {@link #aucune()} repond a tout, et la generation continue exactement comme
 * avant — au hasard, en equilibrant les familles. La coherence est un confort,
 * pas une condition.
 */
public record CoursAffinites(List<Set<Long>> ensembles, List<Set<Long>> incompatibles) {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    /** Au-dela, ce n'est plus une analyse : c'est un modele qui recopie le catalogue. */
    private static final int ENSEMBLES_MAX = 40;

    public static CoursAffinites aucune() {
        return new CoursAffinites(List.of(), List.of());
    }

    public boolean estVide() {
        return ensembles.isEmpty() && incompatibles.isEmpty();
    }

    /**
     * Ces deux defenses se tiennent-elles ?
     *
     * @return +1 si elles figurent dans un meme ensemble, -1 si elles sont
     *         declarees incompatibles, 0 si l'analyse ne dit rien d'elles
     */
    public int affinite(Long une, Long autre) {
        if (une == null || autre == null || une.equals(autre)) {
            return 0;
        }
        for (Set<Long> paire : incompatibles) {
            if (paire.contains(une) && paire.contains(autre)) {
                return -1;
            }
        }
        for (Set<Long> ensemble : ensembles) {
            if (ensemble.contains(une) && ensemble.contains(autre)) {
                return 1;
            }
        }
        return 0;
    }

    /**
     * Ce que vaut l'ajout d'une defense a un cours deja commence.
     *
     * <p>La somme des affinites avec ce qui est deja retenu : une defense qui
     * complete deux des trois autres passe devant une defense qui n'a de
     * rapport avec aucune, et une incompatible recule.</p>
     */
    public int accord(Long candidate, List<Long> dejaRetenues) {
        int total = 0;
        for (Long retenue : dejaRetenues) {
            total += affinite(candidate, retenue);
        }
        return total;
    }

    // ---------------------------------------------------------- lecture

    /** Tolerante : tout ce qui n'est pas exploitable rend {@link #aucune()}. */
    public static CoursAffinites lire(String json, Set<Long> connues) {
        if (json == null || json.isBlank()) {
            return aucune();
        }
        try {
            JsonNode racine = MAPPER.readTree(json);
            return new CoursAffinites(
                    groupes(racine.path("ensembles"), connues, 2),
                    groupes(racine.path("incompatibles"), connues, 2));
        } catch (Exception e) {
            return aucune();
        }
    }

    /**
     * Les groupes d'identifiants, nettoyes.
     *
     * <p>Chaque identifiant doit exister au catalogue : un modele qui en invente
     * un est un cas courant, pas un accident. Un groupe qui tombe en dessous de
     * {@code minimum} apres nettoyage ne dit plus rien et disparait.</p>
     */
    private static List<Set<Long>> groupes(JsonNode noeud, Set<Long> connues, int minimum) {
        List<Set<Long>> groupes = new ArrayList<>();
        if (noeud == null || !noeud.isArray()) {
            return List.copyOf(groupes);
        }
        for (JsonNode groupe : noeud) {
            if (!groupe.isArray()) {
                continue;
            }
            Set<Long> retenus = new LinkedHashSet<>();
            for (JsonNode valeur : groupe) {
                if (valeur.canConvertToLong() && connues.contains(valeur.asLong())) {
                    retenus.add(valeur.asLong());
                }
            }
            if (retenus.size() >= minimum) {
                groupes.add(Set.copyOf(retenus));
            }
            if (groupes.size() >= ENSEMBLES_MAX) {
                break;
            }
        }
        return List.copyOf(groupes);
    }
}
