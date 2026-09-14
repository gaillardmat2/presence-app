package fr.clubsportif.presences.domain;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Les libelles courants d'un club, ranges sous la rubrique legale qui les porte.
 *
 * <h2>Deux choses distinctes, et c'est tout l'objet de cette classe</h2>
 * La <strong>rubrique</strong> ({@link CashCategory}) est imposee : l'etat
 * annuel depose au greffe reprend les huit rubriques du modele belge telles
 * quelles, et elles ne se negocient pas. Le <strong>libelle</strong>, lui, est
 * libre : c'est la phrase qui dira, dans un an, ce que cette ligne recouvrait.
 *
 * <p>Entre les deux manquait un pont. Devant un champ libre, on ecrit
 * « t-shirts », puis « T-Shirt », puis « tshirts club » — et l'annee suivante,
 * trois lignes disent la meme chose sans se regrouper nulle part. Ce plan
 * propose donc les libelles que le club emploie deja, filtres par la rubrique
 * choisie.
 *
 * <h2>D'ou vient cette liste</h2>
 * Des comptes 2022 de l'ASBL, tenus a la main : ceinture, coaching handball,
 * souper club, stage AFAMA, subside, t-shirt, FFFKAMA, volontariat, frais de
 * banque, de bureau, de poste, gestion du site, location de salle, materiel de
 * sport, Saint-Nicolas... Ce ne sont pas des categories inventees pour
 * l'occasion : ce sont les lignes que le tresorier ecrivait deja, et les
 * retrouver proposees evite d'en reinventer une variante.
 *
 * <h2>Ce que ces libelles ne font pas</h2>
 * Ils ne contraignent rien. Le champ reste libre — on peut ecrire « Cotisation
 * trimestre 1 — famille Dupont », qui ne figure dans aucune liste et qui est
 * exactement ce qu'il faut ecrire. Ils ne decident pas non plus de la rubrique :
 * celle-ci se choisit a cote, et un libelle propose sous une rubrique
 * discutable ne coute qu'un changement de rubrique.
 *
 * <p>Le rangement de quelques lignes est d'ailleurs un jugement, pas une
 * evidence : l'indemnite de volontariat sous <em>Remunerations</em>,
 * l'affiliation federale sous <em>Services et biens divers</em>. Un tresorier
 * peut en juger autrement, et il a le dernier mot — la liste ne fait que
 * proposer.</p>
 */
public final class PlanComptable {

    private PlanComptable() {
    }

    private static final Map<CashCategory, List<String>> LIBELLES = construire();

    private static Map<CashCategory, List<String>> construire() {
        Map<CashCategory, List<String>> plan = new LinkedHashMap<>();

        // ------------------------------------------------------------ recettes

        plan.put(CashCategory.COTISATIONS, List.of(
                "Cotisation annuelle",
                "Cotisation trimestrielle",
                "Cotisation — nouvelle inscription",
                "Inscription",
                "Droit d'inscription stage",
                "Rappel de cotisation"));

        plan.put(CashCategory.DONS_ET_LEGS, List.of(
                "Don",
                "Don d'un membre",
                "Soutien d'un commercant",
                "Sponsoring",
                "Legs"));

        plan.put(CashCategory.SUBSIDES, List.of(
                "Subside communal",
                "Subside provincial",
                "Subside federation",
                "Subside ADEPS",
                "Prime a l'emploi sportif",
                "Subside exceptionnel"));

        // Le fourre-tout apparent des comptes 2022 : tout ce qui n'est ni
        // cotisation, ni don, ni subside. C'est la rubrique la plus fournie
        // d'un club qui vit de ses activites, et donc celle ou les propositions
        // servent le plus.
        plan.put(CashCategory.AUTRES_RECETTES, List.of(
                "Vente de t-shirts",
                "Vente de ceintures",
                "Vente de materiel",
                "Souper du club",
                "Barbecue",
                "Saint-Nicolas",
                "Stage AFAMA",
                "Participation stage",
                "Location de salle",
                "Coaching handball",
                "Remboursement recu",
                "Interets bancaires",
                "Divers"));

        // ------------------------------------------------------------ depenses

        // Marchandises : ce qui est achete pour etre revendu ou consomme.
        plan.put(CashCategory.MARCHANDISES, List.of(
                "Achat de t-shirts",
                "Achat de ceintures",
                "Materiel de sport",
                "Petit materiel de sport",
                "Tapis et protections",
                "Boissons et nourriture",
                "Achats Saint-Nicolas",
                "Coupes et medailles"));

        plan.put(CashCategory.REMUNERATIONS, List.of(
                "Indemnite de volontariat",
                "Defraiement moniteur",
                "Frais de deplacement moniteur",
                "Remuneration occasionnelle",
                "Formation d'un moniteur"));

        plan.put(CashCategory.SERVICES_ET_BIENS_DIVERS, List.of(
                "Location de salle",
                "Location de salle — souper",
                "Frais de banque",
                "Frais de bureau",
                "Frais de poste",
                "Gestion du site internet",
                "Nom de domaine et hebergement",
                "Assurance",
                "Restaurant",
                "Repas de reunion",
                "Entretien et reparations",
                "Impression et photocopies",
                "Telephone et internet"));

        plan.put(CashCategory.AUTRES_DEPENSES, List.of(
                "Affiliation FFFKAMA",
                "Affiliation federation",
                "Cotisation a une federation",
                "Frais de stage AFAMA",
                "Souper du club",
                "Barbecue de stage",
                "Saint-Nicolas",
                "Droits d'inscription competition",
                "Divers"));

        return plan;
    }

    /** Les libelles proposes sous cette rubrique. Jamais null. */
    public static List<String> pour(CashCategory rubrique) {
        if (rubrique == null) {
            return List.of();
        }
        return LIBELLES.getOrDefault(rubrique, List.of());
    }

    /**
     * Le plan entier, rubrique par rubrique.
     *
     * <p>Rendu tel quel a l'ecran, qui pose une liste de suggestions par
     * rubrique et bascule de l'une a l'autre. Passer par le modele plutot que
     * d'appeler {@code T(PlanComptable)} depuis le gabarit : les classes
     * statiques sont interdites dans un argument de fragment, et cette
     * distinction-la a deja coute une erreur 500.</p>
     */
    public static Map<CashCategory, List<String>> tout() {
        return LIBELLES;
    }
}
