package fr.clubsportif.presences.service;

import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

/**
 * Lecteur de fichiers CODA (Febelfin), le format d'extrait standard belge.
 *
 * <h2>Pourquoi le CODA plutot qu'un CSV</h2>
 * Ses positions sont fixees par la norme, identiques d'une banque a l'autre.
 * Un CSV, lui, depend de qui l'a produit : deux banques ne nomment pas les
 * memes colonnes de la meme facon, et changent leur export sans prevenir.
 *
 * <h2>La structure, en trois lignes</h2>
 * Un mouvement occupe jusqu'a trois enregistrements de 128 caracteres :
 * <ul>
 *   <li><strong>2.1</strong> — le montant, le signe et la date valeur ;</li>
 *   <li><strong>2.2</strong> — la suite de la communication ;</li>
 *   <li><strong>2.3</strong> — le compte et le nom de la contrepartie.</li>
 * </ul>
 * Les enregistrements 3.x portent des informations complementaires, et les
 * enregistrements 0, 1, 8 et 9 l'entete, les soldes et le pied.
 *
 * <h2>Les positions sont nommees, et testees</h2>
 * Des constantes plutot que des nombres dans le code, et
 * {@code CodaParserTest} verrouille chacune sur un enregistrement complet. Un
 * decalage d'un caractere transforme un montant en un autre montant, tout aussi
 * plausible : c'est exactement le genre d'erreur qu'aucune relecture ne
 * rattrape et qu'un test attrape en une seconde.
 */
@Service
public class CodaParser {

    /** Longueur normalisee d'un enregistrement. */
    private static final int LONGUEUR = 128;

    // --- enregistrement 2.1 : le mouvement -----------------------------
    /** Signe : '0' credit (l'argent entre), '1' debit (l'argent sort). */
    private static final int SIGNE = 31;
    /** Montant : 15 chiffres, trois decimales implicites. */
    private static final int MONTANT = 32;
    private static final int MONTANT_FIN = 47;
    /** Date valeur, JJMMAA. */
    private static final int DATE_VALEUR = 47;
    private static final int DATE_VALEUR_FIN = 53;
    /** Type de communication : '0' libre, '1' structuree. */
    private static final int TYPE_COMMUNICATION = 61;
    private static final int COMMUNICATION = 62;
    private static final int COMMUNICATION_FIN = 115;

    // --- enregistrement 2.2 : la suite de la communication -------------
    private static final int COMMUNICATION_SUITE = 10;
    private static final int COMMUNICATION_SUITE_FIN = 63;

    // --- enregistrement 2.3 : la contrepartie --------------------------
    private static final int COMPTE_TIERS = 10;
    private static final int COMPTE_TIERS_FIN = 47;
    private static final int NOM_TIERS = 47;
    private static final int NOM_TIERS_FIN = 82;

    private static final DateTimeFormatter JJMMAA = DateTimeFormatter.ofPattern("ddMMyy");

    /** Refus presentable : il dit ce qui manque, pas ce qui a plante. */
    public static class CodaException extends RuntimeException {
        public CodaException(String message) {
            super(message);
        }
    }

    /**
     * Lit un fichier CODA et rend ses mouvements, dans l'ordre du fichier.
     *
     * @param contenu le fichier, decode en texte
     */
    public List<MouvementBancaire> lire(String contenu) {
        if (contenu == null || contenu.isBlank()) {
            throw new CodaException("Le fichier est vide.");
        }

        List<MouvementBancaire> mouvements = new ArrayList<>();
        String[] lignes = contenu.split("\\r?\\n");

        // Le mouvement en cours de construction : ses trois enregistrements
        // arrivent l'un apres l'autre, et le suivant ferme le precedent.
        EnCours courant = null;
        boolean vuUnEnregistrement = false;

        for (String brute : lignes) {
            String ligne = brute;
            if (ligne.isBlank()) {
                continue;
            }
            // Certaines banques rognent les blancs de fin. On complete plutot
            // que de refuser : le fichier reste lisible, et un decoupage sur
            // une ligne courte leverait une exception au lieu d'une valeur.
            if (ligne.length() < LONGUEUR) {
                ligne = ligne + " ".repeat(LONGUEUR - ligne.length());
            }
            vuUnEnregistrement = true;

            char type = ligne.charAt(0);
            if (type != '2') {
                // Un enregistrement 3.x complete le mouvement precedent sans le
                // fermer ; tout le reste (0, 1, 8, 9) le ferme.
                if (type != '3' && courant != null) {
                    mouvements.add(courant.fermer());
                    courant = null;
                }
                continue;
            }

            char sousType = ligne.charAt(1);
            switch (sousType) {
                case '1' -> {
                    if (courant != null) {
                        mouvements.add(courant.fermer());
                    }
                    courant = debut(ligne);
                }
                case '2' -> {
                    if (courant != null) {
                        courant.ajouterCommunication(tronquer(ligne, COMMUNICATION_SUITE, COMMUNICATION_SUITE_FIN));
                    }
                }
                case '3' -> {
                    if (courant != null) {
                        courant.iban = iban(tronquer(ligne, COMPTE_TIERS, COMPTE_TIERS_FIN));
                        courant.contrepartie = tronquer(ligne, NOM_TIERS, NOM_TIERS_FIN);
                    }
                }
                default -> {
                    // Sous-type inconnu : ignore plutot que fatal. Une banque
                    // qui ajoute un enregistrement ne doit pas rendre tout le
                    // fichier illisible.
                }
            }
        }

        if (courant != null) {
            mouvements.add(courant.fermer());
        }

        if (!vuUnEnregistrement) {
            throw new CodaException("Le fichier ne contient aucun enregistrement lisible.");
        }
        if (mouvements.isEmpty()) {
            throw new CodaException(
                    "Aucun mouvement trouve dans ce fichier. Est-ce bien un extrait au format CODA ?");
        }
        return mouvements;
    }

    private EnCours debut(String ligne) {
        EnCours courant = new EnCours();

        String chiffres = tronquer(ligne, MONTANT, MONTANT_FIN);
        if (chiffres == null || !chiffres.matches("\\d+")) {
            throw new CodaException("Un montant illisible a ete rencontre : le fichier n'est pas exploitable.");
        }
        // Trois decimales implicites dans la norme ; la base en garde deux.
        // Arrondi et non troncature : en euros la troisieme decimale vaut
        // toujours zero, mais le jour ou elle ne vaudrait pas zero, tronquer
        // ferait disparaitre de l'argent sans que rien ne le signale.
        long millimes = Long.parseLong(chiffres);
        long centimes = (millimes + 5) / 10;
        courant.centimes = ligne.charAt(SIGNE) == '1' ? -centimes : centimes;

        String date = tronquer(ligne, DATE_VALEUR, DATE_VALEUR_FIN);
        if (date == null || !date.matches("\\d{6}")) {
            throw new CodaException("Une date illisible a ete rencontree : le fichier n'est pas exploitable.");
        }
        courant.valeur = LocalDate.parse(date, JJMMAA);

        String communication = tronquer(ligne, COMMUNICATION, COMMUNICATION_FIN);
        if (ligne.charAt(TYPE_COMMUNICATION) == '1') {
            // Communication structuree : douze chiffres, en tete de la zone.
            String douze = communication == null ? "" : communication.replaceAll("\\D", "");
            if (douze.length() >= 12) {
                courant.structuree = douze.substring(0, 12);
            }
        } else {
            courant.ajouterCommunication(communication);
        }
        return courant;
    }

    /** Un mouvement en cours d'assemblage, le temps de ses trois enregistrements. */
    private static final class EnCours {
        LocalDate valeur;
        long centimes;
        String contrepartie;
        String iban;
        String structuree;
        final StringBuilder communication = new StringBuilder();

        void ajouterCommunication(String morceau) {
            if (morceau == null || morceau.isBlank()) {
                return;
            }
            if (!communication.isEmpty()) {
                communication.append(' ');
            }
            communication.append(morceau.trim());
        }

        MouvementBancaire fermer() {
            String texte = communication.toString().trim();
            if (texte.length() > 300) {
                texte = texte.substring(0, 300);
            }
            return new MouvementBancaire(valeur, centimes, contrepartie, iban,
                    texte.isEmpty() ? null : texte, structuree);
        }
    }

    /** Une zone du fichier, nettoyee ; null quand elle est vide. */
    private String tronquer(String ligne, int debut, int fin) {
        if (ligne.length() < fin) {
            return null;
        }
        String zone = ligne.substring(debut, fin).trim();
        return zone.isEmpty() ? null : zone;
    }

    /**
     * Le compte de la contrepartie. La zone accueille aussi bien un IBAN qu'un
     * ancien numero belge a douze chiffres ; on ne garde que ce qui ressemble a
     * un IBAN, plutot que de stocker un identifiant qu'aucun rapprochement ne
     * saura utiliser.
     */
    private String iban(String zone) {
        if (zone == null) {
            return null;
        }
        String propre = zone.replaceAll("[^A-Za-z0-9]", "").toUpperCase(java.util.Locale.ROOT);
        return propre.matches("[A-Z]{2}\\d{2}[A-Z0-9]{10,30}") ? propre : null;
    }
}
