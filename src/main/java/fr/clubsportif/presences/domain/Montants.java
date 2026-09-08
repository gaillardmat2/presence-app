package fr.clubsportif.presences.domain;

/**
 * Lire et ecrire un montant, en centimes.
 *
 * <h2>Un seul lecteur pour toute l'application</h2>
 * La virgule belge et le point anglais doivent etre acceptes tous les deux :
 * refuser l'un aurait fait perdre des saisies sur un detail de clavier. Cette
 * regle etait ecrite dans deux ecrans differents, ce qui garantissait qu'elle
 * finirait par differer de l'un a l'autre.
 *
 * <h2>Le signe appartient a l'appelant</h2>
 * Ce lecteur accepte les montants negatifs : un compte a decouvert existe, et un
 * solde d'ouverture peut l'etre. C'est a chaque usage de refuser le signe qui
 * n'a pas de sens chez lui — une cotisation negative, par exemple.
 */
public final class Montants {

    private Montants() {
    }

    /** Un montant saisi a la main, en centimes. */
    public static long centimes(String saisi) {
        if (saisi == null || saisi.isBlank()) {
            throw new IllegalArgumentException("Le montant est vide");
        }
        String propre = saisi.trim()
                .replace(" ", "")
                .replace(" ", "")
                .replace(",", ".");
        try {
            return Math.round(Double.parseDouble(propre) * 100);
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("« " + saisi + " » n'est pas un montant");
        }
    }

    /** « 1234,56 », le format belge, signe compris. */
    public static String format(long centimes) {
        return CashEntry.format(centimes);
    }
}
