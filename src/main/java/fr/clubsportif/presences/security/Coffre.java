package fr.clubsportif.presences.security;

import javax.crypto.Cipher;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.Base64;

/**
 * Le chiffrement des donnees sensibles ecrites en base.
 *
 * <h2>Pourquoi un chiffrement, et pas un hachage</h2>
 * Les mots de passe sont haches en BCrypt, et c'est la bonne reponse pour eux :
 * un hachage ne se defait pas, on peut seulement verifier qu'une proposition y
 * correspond. Mais un IBAN doit etre <strong>reaffiche</strong> sur une fiche et
 * imprime sur une convention, et une indemnite doit etre multipliee par des
 * heures : ces valeurs-la, il faut pouvoir les relire. Un hachage est donc
 * techniquement impossible ici, et ce qu'il faut est un chiffrement reversible.
 * Les deux ne s'opposent pas, ils ne repondent pas a la meme question.
 *
 * <h2>AES-256-GCM, et pourquoi le GCM compte</h2>
 * GCM est un mode <em>authentifie</em> : il chiffre et signe en meme temps. Une
 * valeur modifiee en base — a la main, par accident, par un tiers — ne se
 * dechiffre pas en donnant un autre IBAN plausible, elle leve une erreur. Un
 * mode simplement chiffrant laisserait passer une alteration sans rien dire, ce
 * qui, sur un numero de compte, est exactement le scenario a eviter.
 *
 * <p>Chaque chiffrement tire un vecteur d'initialisation neuf. Deux moniteurs
 * ayant le meme taux n'ont donc pas la meme valeur en base — sans quoi il
 * suffirait de comparer les lignes pour deduire qui gagne autant que qui.</p>
 *
 * <h2>Perdre la cle, c'est perdre les donnees</h2>
 * Il n'y a pas de recuperation possible : ni par l'application, ni par une
 * sauvegarde, ni par personne. La cle vit dans une variable d'environnement
 * (<code>APP_CRYPTO_KEY</code>) et doit etre conservee ailleurs qu'a ce seul
 * endroit. C'est le prix du chiffrement, et il se paie a l'avance.
 *
 * <h2>Une variable statique, et pourquoi c'est admis ici</h2>
 * Les convertisseurs JPA sont instancies par Hibernate, pas par Spring : ils ne
 * peuvent pas se faire injecter la cle. Elle est donc posee une fois au
 * demarrage, dans un champ ecrit une seule fois et jamais modifie ensuite — de
 * la configuration, pas de l'etat. Toute lecture avant cette pose leve, plutot
 * que d'ecrire en clair sans le dire.
 */
public final class Coffre {

    /** « v1: » dit que la suite est chiffree, et par quelle version du format. */
    public static final String MARQUE = "v1:";

    private static final int TAILLE_IV = 12;
    private static final int TAILLE_MARQUE_AUTH = 128;
    private static final SecureRandom ALEA = new SecureRandom();

    private static volatile SecretKey cle;

    private Coffre() {
    }

    /**
     * Pose la cle, une fois, au demarrage.
     *
     * @param base64 une cle de 32 octets encodee en base64
     */
    static void ouvrir(String base64) {
        byte[] octets;
        try {
            octets = Base64.getDecoder().decode(base64.trim());
        } catch (IllegalArgumentException e) {
            throw new IllegalStateException(
                    "APP_CRYPTO_KEY n'est pas du base64 valide. Attendu : 32 octets encodes en base64.");
        }
        if (octets.length != 32) {
            throw new IllegalStateException(
                    "APP_CRYPTO_KEY doit faire 32 octets une fois decodee (AES-256), et non "
                            + octets.length + ".");
        }
        cle = new SecretKeySpec(octets, "AES");
    }

    public static boolean estOuvert() {
        return cle != null;
    }

    /** Rend « v1:<base64(iv + chiffre)> », ou null si l'entree est nulle. */
    public static String chiffrer(String clair) {
        if (clair == null) {
            return null;
        }
        SecretKey courante = exigerLaCle();
        try {
            byte[] iv = new byte[TAILLE_IV];
            ALEA.nextBytes(iv);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, courante, new GCMParameterSpec(TAILLE_MARQUE_AUTH, iv));
            byte[] chiffre = cipher.doFinal(clair.getBytes(StandardCharsets.UTF_8));

            byte[] tout = new byte[iv.length + chiffre.length];
            System.arraycopy(iv, 0, tout, 0, iv.length);
            System.arraycopy(chiffre, 0, tout, iv.length, chiffre.length);
            return MARQUE + Base64.getEncoder().encodeToString(tout);
        } catch (Exception e) {
            throw new IllegalStateException("Le chiffrement a echoue.", e);
        }
    }

    /**
     * Dechiffre une valeur marquee. Une valeur <strong>sans la marque</strong>
     * est rendue telle quelle : ce sont les lignes ecrites avant que le
     * chiffrement n'existe, et les refuser rendrait l'application inutilisable
     * le temps que la reprise passe. C'est ce qui permet a la reprise unique de
     * s'executer pendant que l'application tourne deja.
     */
    public static String dechiffrer(String stocke) {
        if (stocke == null) {
            return null;
        }
        if (!stocke.startsWith(MARQUE)) {
            return stocke;
        }
        SecretKey courante = exigerLaCle();
        try {
            byte[] tout = Base64.getDecoder().decode(stocke.substring(MARQUE.length()));
            byte[] iv = new byte[TAILLE_IV];
            System.arraycopy(tout, 0, iv, 0, TAILLE_IV);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, courante, new GCMParameterSpec(TAILLE_MARQUE_AUTH, iv));
            byte[] clair = cipher.doFinal(tout, TAILLE_IV, tout.length - TAILLE_IV);
            return new String(clair, StandardCharsets.UTF_8);
        } catch (Exception e) {
            // Mauvaise cle, ou valeur alteree : GCM ne fait pas la difference, et
            // c'est voulu. Le message ne dit rien du contenu attendu.
            throw new IllegalStateException(
                    "Une donnee chiffree n'a pas pu etre relue. La cle APP_CRYPTO_KEY "
                            + "est-elle bien celle qui a servi a l'ecrire ?", e);
        }
    }

    private static SecretKey exigerLaCle() {
        SecretKey courante = cle;
        if (courante == null) {
            throw new IllegalStateException(
                    "Le coffre n'est pas ouvert : APP_CRYPTO_KEY n'a pas ete posee au demarrage.");
        }
        return courante;
    }
}
