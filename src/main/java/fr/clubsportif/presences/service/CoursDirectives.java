package fr.clubsportif.presences.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import fr.clubsportif.presences.domain.Belt;
import fr.clubsportif.presences.domain.CoursTechnique;
import fr.clubsportif.presences.domain.FamilleDefense;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Ce qu'un retour de cours demande aux cours suivants.
 *
 * <h2>Volontairement pauvre</h2>
 * Deux familles a favoriser ou a espacer, deux listes de defenses a remettre au
 * programme ou a mettre de cote, et une phrase lisible. Rien de plus. Une
 * consigne riche serait une consigne que personne ne peut verifier — et la
 * verite de ce qui a ete demande reste le commentaire d'origine, conserve mot
 * pour mot a cote, jamais reecrit.
 *
 * <h2>Pourquoi c'est range en JSON dans une colonne de texte</h2>
 * Parce que cette structure n'est interrogee par aucune requete : on la lit
 * toujours pour une seance precise, jamais pour chercher « les seances ou l'on
 * a demande moins de projections ». Cinq colonnes et une table de jointure
 * auraient coute une migration a chaque champ ajoute, pour une donnee qu'on ne
 * filtre pas.
 *
 * <p>La lecture est <strong>tolerante</strong> : un texte qui n'est pas du JSON
 * — une consigne ecrite a la main, ou celle d'une version anterieure — n'est pas
 * une erreur, c'est un resume sans directive. C'est aussi ce qui fait
 * fonctionner le module sans assistant.</p>
 */
public record CoursDirectives(String resume,
                              FamilleDefense privilegier,
                              FamilleDefense eviter,
                              Set<Long> aRevoir,
                              Set<Long> aEcarter) {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    public static CoursDirectives aucune() {
        return new CoursDirectives("", null, null, Set.of(), Set.of());
    }

    public static CoursDirectives resumeSeul(String texte) {
        return new CoursDirectives(texte == null ? "" : texte.trim(), null, null, Set.of(), Set.of());
    }

    public String getResume() {
        return resume;
    }

    public boolean aUnResume() {
        return resume != null && !resume.isBlank();
    }

    // --------------------------------------------------------------- lecture

    /** Rend {@code null} quand la colonne ne porte aucune directive exploitable. */
    public static CoursDirectives lire(String stocke) {
        if (stocke == null || stocke.isBlank()) {
            return null;
        }
        String texte = stocke.trim();
        if (!texte.startsWith("{")) {
            return resumeSeul(texte);
        }
        try {
            JsonNode lu = MAPPER.readTree(texte);
            return new CoursDirectives(
                    lu.path("resume").asText(""),
                    famille(lu.path("privilegier").asText(null)),
                    famille(lu.path("eviter").asText(null)),
                    identifiants(lu.path("revoir")),
                    identifiants(lu.path("ecarter")));
        } catch (Exception e) {
            // Une consigne illisible ne doit pas empecher d'afficher le cours :
            // on la rend telle quelle, en clair, et le moniteur en fait ce qu'il
            // veut.
            return resumeSeul(texte);
        }
    }

    /** Le texte a montrer a l'ecran, quel que soit ce que porte la colonne. */
    public static String resumeDe(String stocke) {
        CoursDirectives lues = lire(stocke);
        return lues == null ? "" : lues.resume();
    }

    // -------------------------------------------------------------- ecriture

    public String enJson() {
        ObjectNode racine = MAPPER.createObjectNode();
        racine.put("resume", resume == null ? "" : resume);
        if (privilegier != null) {
            racine.put("privilegier", privilegier.name());
        }
        if (eviter != null) {
            racine.put("eviter", eviter.name());
        }
        ArrayNode revoir = racine.putArray("revoir");
        for (Long id : aRevoir) {
            revoir.add(id);
        }
        ArrayNode ecarter = racine.putArray("ecarter");
        for (Long id : aEcarter) {
            ecarter.add(id);
        }
        return racine.toString();
    }

    // ------------------------------------------------- ce que la generation lit

    /**
     * Cette defense est-elle mise de cote ?
     *
     * <p>Seule une defense nommement ecartee l'est vraiment. Une <em>famille</em>
     * a espacer ne disparait pas : l'exclure viderait le cours d'une ceinture qui
     * n'a que cela au programme. Elle recule dans l'ordre — voir
     * {@link #priorite}.</p>
     */
    public boolean evite(CoursTechnique technique) {
        return technique.getId() != null && aEcarter.contains(technique.getId());
    }

    /**
     * Plus le nombre est petit, plus la defense passe devant.
     *
     * <h2>Pourquoi l'ecart est plafonne</h2>
     * Ce qui est au niveau de la ceinture passe devant : une bleue doit
     * decouvrir avant de reviser. Mais la penalite des niveaux inferieurs est
     * <strong>bornee</strong>, et c'est essentiel. Un classement strict par rang
     * decroissant faisait qu'une ceinture noire ne voyait jamais une technique
     * de blanche tant qu'il existait quatre techniques marron ou bleues : la
     * regle « une technique vue pour la blanche reste connue de toutes celles au
     * dessus » etait vraie en droit et jamais exercee en fait. Plafonnee, la
     * penalite laisse les anciens niveaux revenir dans le tirage.
     */
    public int priorite(CoursTechnique technique, Belt niveau) {
        int score = ecart(technique.getNiveau(), niveau);
        if (technique.getId() != null && aRevoir.contains(technique.getId())) {
            score -= 20;
        }
        if (privilegier != null && technique.getFamille() == privilegier) {
            score -= 5;
        }
        if (eviter != null && technique.getFamille() == eviter) {
            score += 15;
        }
        return score;
    }

    /** 0 au niveau meme, puis 3, 4, 5… sans jamais depasser 6. */
    private static int ecart(Belt source, Belt niveau) {
        if (source == null || niveau == null || source.getCategory() != niveau.getCategory()) {
            return 6;
        }
        int marches = niveau.getRank() - source.getRank();
        return marches <= 0 ? 0 : Math.min(2 + marches, 6);
    }

    // --------------------------------------------------------------- outils

    private static FamilleDefense famille(String nom) {
        if (nom == null || nom.isBlank() || "null".equalsIgnoreCase(nom)) {
            return null;
        }
        for (FamilleDefense famille : FamilleDefense.values()) {
            if (famille.name().equalsIgnoreCase(nom.trim())) {
                return famille;
            }
        }
        return null;
    }

    private static Set<Long> identifiants(JsonNode noeud) {
        Set<Long> ids = new LinkedHashSet<>();
        if (noeud == null || !noeud.isArray()) {
            return Set.copyOf(ids);
        }
        for (JsonNode valeur : noeud) {
            if (valeur.canConvertToLong()) {
                ids.add(valeur.asLong());
            }
        }
        return Set.copyOf(ids);
    }

    /** Ne garde que des identifiants du club : le modele peut en inventer. */
    public static Set<Long> filtrer(Set<Long> proposes, List<CoursTechnique> connues) {
        Set<Long> retenus = new LinkedHashSet<>();
        for (Long id : proposes) {
            for (CoursTechnique technique : connues) {
                if (technique.getId() != null && technique.getId().equals(id)) {
                    retenus.add(id);
                }
            }
        }
        return Set.copyOf(retenus);
    }
}
