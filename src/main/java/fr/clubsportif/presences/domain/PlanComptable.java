package fr.clubsportif.presences.domain;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Le plan comptable du club : ses sous-categories, rangees sous la rubrique
 * legale qui les porte.
 *
 * <h2>Deux niveaux, et c'est tout l'objet de cette classe</h2>
 * La <strong>rubrique</strong> ({@link CashCategory}) est imposee : l'etat
 * annuel depose au greffe reprend les huit rubriques du modele belge telles
 * quelles, et elles ne se negocient pas. La <strong>sous-categorie</strong>,
 * elle, appartient au club : c'est la ligne qui dira, dans un an, ce que ce
 * montant recouvrait. « Depense - Marchandises - Materiel de sport » se lit sur
 * ces deux niveaux, et l'etat annuel les affiche l'un sous l'autre.
 *
 * <h2>Ce sont les mots du club, pas les miens</h2>
 * Ces libelles sont repris <strong>tels quels</strong> des comptes 2022 de
 * l'ASBL, tenus a la main : T-SHIRT, FFFKAMA, Volontariat, Souper club, Resto
 * reunion, Gestion site internet, Petit materiel de sport. Une version
 * precedente les avait « normalises » — « Achat de t-shirts », « Indemnite de
 * volontariat », « Affiliation FFFKAMA » — ce qui etait plus explicite et
 * faisait perdre l'essentiel : l'etat de cette annee ne se comparait plus d'un
 * coup d'oeil a ceux d'avant. Le vocabulaire d'un club est une donnee, pas une
 * imprecision a corriger.
 *
 * <p>Consequence assumee : « T-SHIRT » figure des deux cotes, en recette et en
 * depense, comme dans la feuille d'origine. La rubrique legale dit deja de quel
 * cote on est ; repeter « achat » et « vente » dans le libelle n'ajouterait
 * rien a la lecture.</p>
 *
 * <h2>Ce que ces lignes ne font pas</h2>
 * Elles ne contraignent rien. Le libelle reste libre — on peut ecrire
 * « Cotisation trimestre 1 - famille Dupont », qui ne figure dans aucune liste
 * et qui est exactement ce qu'il faut ecrire. Un mouvement dont le libelle ne
 * correspond a aucune ligne apparait quand meme dans l'etat annuel, signale :
 * le faire disparaitre au nom de la nomenclature donnerait un total de rubrique
 * que la somme de ses lignes ne retrouve pas.
 *
 * <h2>Deux endroits ou j'ai du trancher</h2>
 * Le <strong>rangement sous les rubriques legales</strong> : la feuille 2022
 * est plate, elle n'en a aucune. Volontariat sous <em>Remunerations</em>,
 * FFFKAMA sous <em>Autres depenses</em>, Saint-Nicolas sous
 * <em>Marchandises</em> — un tresorier peut en juger autrement, et il a le
 * dernier mot : la rubrique se change a cote du libelle, sur la fiche du
 * mouvement.
 *
 * <p>Les <strong>rubriques que 2022 n'a jamais utilisees</strong> : « Dons et
 * legs » et « Remunerations » n'ont aucune ligne dans la feuille d'origine. Les
 * laisser vides les rendrait inutilisables — rien a choisir le jour ou un don
 * arrive, ou ou le club engagerait quelqu'un. Elles gardent donc quelques
 * entrees generiques, les seules de ce fichier qui ne viennent pas des comptes
 * du club.</p>
 *
 * <h2>Le volontariat ne va PAS sous Remunerations</h2>
 * Il y a ete range un temps, et c'etait faux. L'avis de la Commission des
 * normes comptables sur les indemnites pour volontariat est explicite : ces
 * indemnites <em>« ne doivent donc pas etre enregistrees dans le compte 62
 * Remunerations, charges sociales et pensions, mais dans un sous-compte du
 * compte 61 Services et biens divers »</em>. Ce n'est pas une subtilite de
 * presentation : une indemnite de volontariat n'est pas un salaire, elle ne
 * porte ni cotisation sociale ni precompte, et la ranger sous Remunerations
 * ferait apparaitre au greffe une masse salariale que le club n'a pas.
 *
 * <p>Sur les comptes 2022 la ligne pesait 5 064,32 EUR — de loin la plus
 * grosse apres FFFKAMA. La bonne rubrique est donc <em>Services et biens
 * divers</em>, ou elle se trouve desormais.</p>
 *
 * <h2>Ce qui reste un jugement, faute de texte</h2>
 * Le rangement de FFFKAMA et de la cotisation federale sous <em>Autres
 * depenses</em>, et celui de Saint-Nicolas sous <em>Marchandises</em>, ne
 * s'appuient sur aucun avis : ils se defendent et se discutent. La rubrique se
 * change mouvement par mouvement, a cote du libelle.
 */
public final class PlanComptable {

    private PlanComptable() {
    }

    private static final Map<CashCategory, List<String>> LIBELLES = construire();

    private static Map<CashCategory, List<String>> construire() {
        Map<CashCategory, List<String>> plan = new LinkedHashMap<>();

        // ------------------------------------------------------------ recettes

        plan.put(CashCategory.COTISATIONS, List.of(
                "Cotisation",
                "Inscription"));

        // Aucune ligne en 2022 : les trois entrees ci-dessous sont generiques,
        // et sont les seules du fichier a ne pas venir des comptes du club.
        plan.put(CashCategory.DONS_ET_LEGS, List.of(
                "Don",
                "Sponsoring",
                "Legs"));

        plan.put(CashCategory.SUBSIDES, List.of(
                "Subside"));

        // Le fourre-tout apparent de la feuille 2022 : tout ce qui n'est ni
        // cotisation, ni don, ni subside. C'est la rubrique la plus fournie
        // d'un club qui vit de ses activites.
        plan.put(CashCategory.AUTRES_RECETTES, List.of(
                "Ceinture",
                "T-SHIRT",
                "Souper club",
                "Stage AFAMA",
                "Location salle stage",
                "Coaching handball",
                "Divers"));

        // ------------------------------------------------------------ depenses

        // Ce qui est achete pour etre revendu ou consomme. « Ceinture » et
        // « T-SHIRT » portent le meme nom qu'en recette : la rubrique dit deja
        // de quel cote on est.
        plan.put(CashCategory.MARCHANDISES, List.of(
                "T-SHIRT",
                "Ceinture",
                "Matériel de sport",
                "Petit matériel de sport",
                "Saint-Nicolas"));

        // Vide dans les comptes 2022, et ce n'est pas un oubli : le club ne paie
        // personne. Deux entrees generiques pour que la rubrique reste
        // utilisable le jour ou il engagerait quelqu'un.
        //
        // « Volontariat » vivait ici, et c'etait une erreur — voir la note sur
        // les indemnites de volontariat en tete de classe.
        plan.put(CashCategory.REMUNERATIONS, List.of(
                "Salaire",
                "Charges sociales"));

        plan.put(CashCategory.SERVICES_ET_BIENS_DIVERS, List.of(
                "Volontariat",
                "Location salle",
                "Location salle souper",
                "Réservation souper club",
                "Frais de banque",
                "Frais de bureau",
                "Frais de poste",
                "Gestion site internet",
                "Restaurant",
                "Resto réunion"));

        plan.put(CashCategory.AUTRES_DEPENSES, List.of(
                "FFFKAMA",
                "Cotisation",
                "Stage AFAMA",
                "BBQ stage",
                "Souper club",
                "Divers"));

        return plan;
    }

    /** Les sous-categories proposees sous cette rubrique. Jamais null. */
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
