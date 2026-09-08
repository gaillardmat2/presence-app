package fr.clubsportif.presences.domain;

import java.util.ArrayList;
import java.util.List;

/**
 * Reconnait, dans le libelle d'un versement, de quel membre il vient.
 *
 * <h2>Ce qu'on lit sur un extrait</h2>
 * Une cotisation arrive avec, dans la communication, le nom du membre — souvent
 * accompagne du nom d'une mutualite, quand celle-ci intervient dans les frais
 * sportifs. Ce sont deux signaux <em>independants</em>, et c'est leur reunion
 * qui fait une reconnaissance solide : un patronyme seul se rencontre aussi sur
 * un remboursement quelconque.
 *
 * <h2>Pourquoi rien n'est rattache tout seul</h2>
 * Rattacher de l'argent a la mauvaise personne sur une ressemblance de nom est
 * difficile a rattraper : la somme apparait sur une fiche ou elle n'a rien a
 * faire, et manque sur celle ou on la cherche. Cette classe ne decide donc rien.
 * Elle <strong>propose</strong>, en disant sur quoi elle s'appuie, et un humain
 * tranche. Une homonymie produit deux propositions, pas un choix arbitraire.
 *
 * <p>Sans dependance : la logique est du texte, et se teste comme telle.</p>
 */
public final class FeeMatcher {

    /**
     * Un membre du club, reduit a ce qu'un libelle peut contenir.
     *
     * <p>Les {@code getX()} sont la pour les gabarits : SpEL cherche un
     * accesseur nomme ainsi, pas l'accesseur canonique d'un record. Sans eux,
     * la page tombe en 500 a l'affichage — une faute que rien ne signale a la
     * compilation.</p>
     */
    public record Personne(Long id, String prenom, String nom) {

        public Long getId() {
            return id;
        }

        public String getPrenom() {
            return prenom;
        }

        public String getNom() {
            return nom;
        }
    }

    /**
     * Ce qui a ete reconnu dans le libelle.
     *
     * @param nomComplet    nom <em>et</em> prenom trouves
     * @param nomSeul       le patronyme seul
     * @param mutuelle      le nom de mutualite trouve, ou null
     * @param montantAttendu le montant correspond a un tarif du bareme
     */
    public record Indices(boolean nomComplet, boolean nomSeul, String mutuelle, boolean montantAttendu) {

        /**
         * La force de la reconnaissance, de 1 a 3.
         *
         * <p>Un signal ne suffit jamais : c'est la regle. Le nom complet vaut
         * deja deux points parce qu'il porte deja deux informations qui
         * concordent ; un patronyme seul en vaut un, et n'est propose que
         * flanque d'un second signal.</p>
         */
        public int force() {
            int points = nomComplet ? 2 : nomSeul ? 1 : 0;
            if (mutuelle != null) {
                points++;
            }
            if (montantAttendu) {
                points++;
            }
            return Math.min(points, 3);
        }

        public boolean suffisant() {
            return force() >= 2;
        }

        // Pour les gabarits : voir Personne.

        public boolean isNomComplet() {
            return nomComplet;
        }

        public boolean isNomSeul() {
            return nomSeul;
        }

        public String getMutuelle() {
            return mutuelle;
        }

        public boolean isMontantAttendu() {
            return montantAttendu;
        }
    }

    /** Une proposition : cette ligne vient peut-etre de cette personne. */
    public record Proposition(Personne personne, Indices indices) {

        public Personne getPersonne() {
            return personne;
        }

        public Indices getIndices() {
            return indices;
        }
    }

    private FeeMatcher() {
    }

    /**
     * Les propositions pour un libelle, les plus sures d'abord.
     *
     * @param libelle        le texte a lire, tel quel
     * @param gens           les membres du club a reconnaitre
     * @param mutuelles      les noms de mutualite a chercher, deja normalises
     * @param montantAttendu vrai si le montant correspond a un tarif du bareme
     */
    public static List<Proposition> proposer(String libelle,
                                             List<Personne> gens,
                                             List<String> mutuelles,
                                             boolean montantAttendu) {
        List<Proposition> propositions = new ArrayList<>();
        String texte = Mutuelles.normalise(libelle);
        if (texte.isBlank() || gens == null || gens.isEmpty()) {
            return propositions;
        }
        String mutuelle = Mutuelles.dans(texte, mutuelles);

        for (Personne personne : gens) {
            boolean nom = contientMot(texte, personne.nom());
            boolean prenom = contientMot(texte, personne.prenom());
            if (!nom && !prenom) {
                continue;
            }
            // Un prenom seul ne suffit pas a designer quelqu'un : « Marie » se
            // trouve dans dix familles. Le patronyme est le pivot.
            if (!nom) {
                continue;
            }
            Indices indices = new Indices(nom && prenom, nom && !prenom, mutuelle, montantAttendu);
            if (indices.suffisant()) {
                propositions.add(new Proposition(personne, indices));
            }
        }

        propositions.sort((a, b) -> Integer.compare(b.indices().force(), a.indices().force()));
        return propositions;
    }

    /**
     * Ce nom figure-t-il dans le texte, en mots entiers ?
     *
     * <p>Les limites de mot ne sont pas un raffinement : sans elles, « LEE » se
     * reconnaitrait dans « COLLEEN », et « MARC » dans « MARCHE ». Un nom
     * compose — VAN DEN BERGHE — est cherche d'un seul tenant, dans l'ordre.</p>
     */
    static boolean contientMot(String texteNormalise, String nom) {
        String cherche = Mutuelles.normalise(nom);
        if (cherche.length() < 3) {
            // Deux lettres se retrouvent partout ; on prefere ne rien proposer
            // a proposer n'importe qui.
            return false;
        }
        return contientPhrase(texteNormalise, cherche);
    }

    /**
     * Le nom, entoure d'espaces ou de bords de texte des deux cotes.
     *
     * <p>La recherche recommence apres chaque occurrence : « LEE » dans
     * « COLLEEN LEE » se rencontre d'abord au milieu d'un mot, et s'arreter la
     * ferait manquer la vraie.</p>
     */
    private static boolean contientPhrase(String texte, String cherche) {
        int depuis = 0;
        while (true) {
            int i = texte.indexOf(cherche, depuis);
            if (i < 0) {
                return false;
            }
            boolean gauche = i == 0 || texte.charAt(i - 1) == ' ';
            int fin = i + cherche.length();
            boolean droite = fin == texte.length() || texte.charAt(fin) == ' ';
            if (gauche && droite) {
                return true;
            }
            depuis = i + 1;
        }
    }
}
