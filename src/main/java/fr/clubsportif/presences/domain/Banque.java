package fr.clubsportif.presences.domain;

import java.util.List;

/**
 * La banque d'ou vient un extrait, declaree au moment de l'import.
 *
 * <h2>Pourquoi la demander plutot que la deviner</h2>
 * Un CSV ne porte aucune signature : rien, dans le fichier, ne dit quelle
 * banque l'a produit. On pourrait la deduire des noms de colonnes — et on se
 * tromperait le jour ou deux banques nomment une colonne pareil, sans que rien
 * ne le signale. La personne qui telecharge le fichier, elle, sait d'ou il
 * vient : le lui demander coute une liste deroulante et supprime la question.
 *
 * <h2>Ce que la banque decide</h2>
 * Deux choses, et elles se completent.
 *
 * <p>D'abord un <strong>profil de colonnes</strong> : les noms d'en-tete que
 * cette banque emploie, essayes avant le dictionnaire general. Un profil ne
 * remplace pas la reconnaissance automatique, il passe devant : ce qu'il ne
 * nomme pas est cherche comme avant. Une banque dont l'export change n'echoue
 * donc pas, elle retombe sur la reconnaissance — et c'est bien le comportement
 * voulu, un import qui degrade valant mieux qu'un import qui refuse.
 *
 * <p>Ensuite le <strong>reglage manuel</strong> : il est retenu par club
 * <em>et par banque</em>. Un club qui tient deux comptes dans deux banques
 * reglait auparavant ses colonnes pour l'une et cassait l'autre, puisqu'il n'y
 * avait qu'un reglage. C'est ce que cette enumeration ouvre.
 *
 * <h2>Seule ING est profilee aujourd'hui, et c'est honnete</h2>
 * Tous les extraits importes jusqu'ici viennent d'ING, et son profil a ete
 * ecrit sur un export reel. Ecrire de memoire les colonnes de six autres
 * banques donnerait une liste rassurante et fausse ; les autres entrees sont
 * donc la pour etre <em>choisies</em> — l'import passe alors par la
 * reconnaissance automatique, exactement comme avant — et leur profil s'ecrira
 * le jour ou quelqu'un aura le fichier sous les yeux.
 */
public enum Banque {

    /**
     * Profil verifie sur un export « Mouvements » d'ING Belgique : onze
     * colonnes, separateur point-virgule, en-tete en premiere ligne.
     *
     * <p>Deux details valent la peine d'etre notes. La <em>date comptable</em>
     * l'emporte sur la date valeur : celle du 31/12 d'une annee peut porter une
     * operation comptabilisee le 01/01 de la suivante, et suivre la date valeur
     * rangerait la ligne dans le mauvais exercice. Et il n'y a pas de colonne
     * de nom : ING l'ecrit dans la phrase du libelle (« ... Vers: FFFKAMA -
     * BE65... »), d'ou elle est extraite a la lecture.</p>
     */
    ING("ING", new Profil(
            List.of("date comptable"),
            List.of("montant"),
            List.of(),
            List.of(),
            List.of(),
            List.of("compte contrepartie"),
            List.of("libelles"),
            List.of(),
            List.of("devise"),
            List.of("details du mouvement"))),

    BELFIUS("Belfius", null),
    KBC("KBC", null),
    CBC("CBC", null),
    BNP_PARIBAS_FORTIS("BNP Paribas Fortis", null),
    CRELAN("Crelan", null),
    ARGENTA("Argenta", null),
    AXA("AXA Banque", null),
    BEOBANK("Beobank", null),

    /** Une banque sans profil : reconnaissance automatique, comme avant. */
    AUTRE("Une autre banque", null);

    /**
     * Les noms d'en-tete propres a une banque, champ par champ.
     *
     * <p>En minuscules, sans accents et <strong>sans apostrophe</strong> : les
     * en-tetes lus sont normalises ainsi avant comparaison, et un nom qui garde
     * son accent ne peut jamais correspondre. Une liste vide veut dire « cette
     * banque n'a pas cette colonne » — pas « cherche ailleurs » : le
     * dictionnaire general prend le relais dans les deux cas.</p>
     */
    public record Profil(List<String> dates,
                         List<String> montants,
                         List<String> debits,
                         List<String> credits,
                         List<String> contreparties,
                         List<String> ibans,
                         List<String> libelles,
                         List<String> structurees,
                         List<String> pieces,
                         List<String> details) {
    }

    private final String label;
    private final Profil profil;

    Banque(String label, Profil profil) {
        this.label = label;
        this.profil = profil;
    }

    public String getLabel() {
        return label;
    }

    public Profil getProfil() {
        return profil;
    }

    /** Un profil ecrit sur un fichier reel, ou rien. Sert a le dire a l'ecran. */
    public boolean isProfilee() {
        return profil != null;
    }

    /**
     * La banque par defaut a l'import.
     *
     * <p>ING, parce que c'est celle du club et que tous les extraits deja
     * importes en viennent. Un defaut qui correspond au cas courant evite la
     * faute la plus probable : valider la liste sans la lire.</p>
     */
    public static Banque defaut() {
        return ING;
    }

    /** Tolerante : une valeur inconnue ou absente rend {@link #AUTRE}. */
    public static Banque lire(String nom) {
        if (nom == null || nom.isBlank()) {
            return AUTRE;
        }
        for (Banque banque : values()) {
            if (banque.name().equalsIgnoreCase(nom.trim())) {
                return banque;
            }
        }
        return AUTRE;
    }
}
