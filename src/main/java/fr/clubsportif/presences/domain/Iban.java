package fr.clubsportif.presences.domain;

import java.util.Locale;

/**
 * La forme d'un numero de compte, en un seul endroit.
 *
 * <h2>Pourquoi cette classe existe</h2>
 * La regle vivait dans {@code ClubService}, en methode privee, du temps ou un
 * seul ecran saisissait un IBAN. Ils sont trois desormais — la fiche du club,
 * l'onglet Parametre de la comptabilite, et le profil d'un moniteur qui declare
 * son compte de versement. Trois copies d'une meme regle finissent toujours par
 * diverger, et le jour ou cela arrive on obtient un compte accepte d'un cote et
 * refuse de l'autre, sans que rien n'explique pourquoi.
 *
 * <h2>Ce qui est verifie, et ce qui ne l'est pas</h2>
 * La <strong>forme</strong> : deux lettres de pays, deux chiffres de controle,
 * puis dix a trente caracteres alphanumeriques. Les espaces et la ponctuation
 * sont retires, les lettres passees en majuscules. La cle de controle
 * arithmetique (modulo 97) n'est <em>pas</em> verifiee : elle attraperait une
 * faute de frappe de plus, au prix d'un refus incomprehensible sur un compte
 * etranger a la numerotation inhabituelle. Le club se relit ; l'application
 * l'aide, elle ne le remplace pas.
 */
public final class Iban {

    private Iban() {
    }

    /**
     * Rend l'IBAN normalise, ou null si rien n'a ete saisi.
     *
     * @throws IllegalArgumentException si la saisie n'a pas la forme d'un IBAN
     */
    public static String propre(String valeur) {
        if (valeur == null || valeur.isBlank()) {
            return null;
        }
        String propre = valeur.replaceAll("[^A-Za-z0-9]", "").toUpperCase(Locale.ROOT);
        if (!propre.matches("[A-Z]{2}\\d{2}[A-Z0-9]{10,30}")) {
            throw new IllegalArgumentException(
                    "Ce numero de compte n'a pas la forme d'un IBAN. Exemple : BE68 5390 0754 7034.");
        }
        return propre;
    }
}
