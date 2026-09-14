package fr.clubsportif.presences.service;

import fr.clubsportif.presences.domain.CashCategory;
import fr.clubsportif.presences.domain.PlanComptable;
import fr.clubsportif.presences.domain.PlanComptableLine;
import fr.clubsportif.presences.repository.PlanComptableLineRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Le plan comptable tel qu'il s'affiche : l'historique fige de
 * {@link PlanComptable}, complete des sous-categories qu'un administrateur
 * systeme a ajoutees depuis, en base.
 *
 * <h2>Deux couches, jamais melangees dans le code</h2>
 * {@link PlanComptable} reste la classe statique, sans dependance a la base :
 * c'est un choix assume dans sa propre documentation, et rien ici n'y touche.
 * Cette classe-ci est la seule a lire {@link PlanComptableLineRepository} ; le
 * reste de l'application — {@link CashBookService}, les formulaires — passe
 * desormais par elle plutot que par l'appel statique, pour voir les deux
 * couches sans le savoir.
 */
@Service
public class PlanComptableService {

    private final PlanComptableLineRepository lines;

    public PlanComptableService(PlanComptableLineRepository lines) {
        this.lines = lines;
    }

    /**
     * Les sous-categories proposees sous cette rubrique : celles des comptes
     * 2022, dans leur ordre, puis celles ajoutees depuis, par ordre
     * alphabetique — l'ordre dans lequel {@link PlanComptableLineRepository}
     * les rend.
     */
    public List<String> pour(CashCategory rubrique) {
        List<String> libelles = new ArrayList<>(PlanComptable.pour(rubrique));
        for (PlanComptableLine ligne : lines.findByCategoryOrderByLabelAsc(rubrique)) {
            libelles.add(ligne.getLabel());
        }
        return libelles;
    }

    /** Le plan entier, rubrique par rubrique — rendu tel quel a l'ecran. */
    public Map<CashCategory, List<String>> tout() {
        Map<CashCategory, List<String>> plan = new LinkedHashMap<>();
        for (CashCategory rubrique : CashCategory.values()) {
            plan.put(rubrique, pour(rubrique));
        }
        return plan;
    }

    /** Les lignes ajoutees par un administrateur — les seules qu'on peut retirer. */
    public List<PlanComptableLine> ajoutees() {
        return lines.findAllByOrderByCategoryAscLabelAsc();
    }

    /**
     * Ajoute une sous-categorie sous une rubrique. Reservee au sysadmin — le
     * controleur verifie le role avant d'appeler cette methode.
     *
     * <p>Refuse un libelle deja present, sous cette rubrique, en ignorant la
     * casse : « volontariat » et « Volontariat » compteraient sinon comme deux
     * lignes qui ne se regroupent jamais dans l'etat annuel.</p>
     */
    public PlanComptableLine ajouter(CashCategory rubrique, String libelle) {
        if (rubrique == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Choisissez une rubrique.");
        }
        String propre = libelle == null ? "" : libelle.trim();
        if (propre.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Le libellé ne peut pas être vide.");
        }
        if (propre.length() > 160) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Le libellé est trop long.");
        }
        String cle = propre.toLowerCase(Locale.ROOT);
        for (String existant : pour(rubrique)) {
            if (existant.toLowerCase(Locale.ROOT).equals(cle)) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        "« " + propre + " » figure déjà sous cette rubrique.");
            }
        }
        PlanComptableLine ligne = new PlanComptableLine();
        ligne.setCategory(rubrique);
        ligne.setLabel(propre);
        return lines.save(ligne);
    }

    /**
     * Retire une sous-categorie ajoutee. Ne porte que sur les lignes de cette
     * table : celles de {@link PlanComptable} n'y sont pas et ne peuvent donc
     * pas etre retirees par ce chemin — elles sont l'historique du club, pas
     * un reglage.
     */
    public void retirer(Long id) {
        lines.deleteById(id);
    }
}
