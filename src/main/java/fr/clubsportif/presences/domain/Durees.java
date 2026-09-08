package fr.clubsportif.presences.domain;

/**
 * Lire et ecrire une duree de prestation, en minutes.
 *
 * <h2>On ecrit « 1h30 », pas « 90 »</h2>
 * Un moniteur qui corrige une feuille pense en heures et en minutes. Exiger le
 * total en minutes, c'est demander une conversion mentale a chaque ligne — et
 * une conversion mentale repetee finit par produire un 130 la ou il fallait 90.
 * Les trois ecritures naturelles sont donc acceptees : {@code 90},
 * {@code 1h30}, {@code 1:30}.
 *
 * <h2>Vide n'est pas zero</h2>
 * Une saisie vide efface le temps encode ; elle ne le met pas a zero. Zero
 * voudrait dire « venu pour rien », ce qui n'est pas la meme information que
 * « pas encore encode » — et c'est cette derniere qu'on cherche a reperer.
 */
public final class Durees {

    /** Douze heures : au-dela, c'est une faute de frappe, pas un stage. */
    public static final int MINUTES_MAX = 720;

    private Durees() {
    }

    /**
     * Les minutes lues d'une saisie, ou null si elle est vide.
     *
     * @throws IllegalArgumentException si la saisie n'est pas une duree
     */
    public static Integer minutes(String saisi) {
        if (saisi == null || saisi.isBlank()) {
            return null;
        }
        String propre = saisi.trim().toLowerCase()
                .replace(" ", "")
                .replace(" ", "")
                .replace("min", "")
                .replace(':', 'h');

        try {
            int minutes;
            int h = propre.indexOf('h');
            if (h < 0) {
                minutes = Integer.parseInt(propre);
            } else {
                String heures = propre.substring(0, h);
                String reste = propre.substring(h + 1);
                minutes = (heures.isEmpty() ? 0 : Integer.parseInt(heures)) * 60
                        + (reste.isEmpty() ? 0 : Integer.parseInt(reste));
            }
            if (minutes < 0) {
                throw new IllegalArgumentException(
                        "Une durée négative n'existe pas : « " + saisi + " ».");
            }
            if (minutes > MINUTES_MAX) {
                throw new IllegalArgumentException(
                        "« " + saisi + " » fait plus de douze heures : c'est une faute de frappe, "
                                + "pas une séance.");
            }
            // Zero efface, comme une saisie vide : « venu pour rien » ne
            // s'encode pas, et on ne veut pas le confondre avec « pas encodé ».
            return minutes == 0 ? null : minutes;
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException(
                    "« " + saisi + " » n'est pas une durée. Écrivez 90, 1h30 ou 1:30.");
        }
    }

    /** « 1 h 30 », « 45 min », ou une chaine vide si rien n'est encode. */
    public static String label(Integer minutes) {
        if (minutes == null || minutes <= 0) {
            return "";
        }
        int heures = minutes / 60;
        int reste = minutes % 60;
        if (heures == 0) {
            return reste + " min";
        }
        return reste == 0 ? heures + " h" : heures + " h " + String.format("%02d", reste);
    }

    /** « 1h30 », la forme compacte qu'on remet dans un champ de saisie. */
    public static String saisie(Integer minutes) {
        if (minutes == null || minutes <= 0) {
            return "";
        }
        return (minutes / 60) + "h" + String.format("%02d", minutes % 60);
    }
}
