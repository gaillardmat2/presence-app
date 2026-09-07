package fr.clubsportif.presences.service;

import fr.clubsportif.presences.config.AppProperties;
import fr.clubsportif.presences.domain.Club;
import fr.clubsportif.presences.domain.StatementFormat;
import fr.clubsportif.presences.domain.StatementSource;
import fr.clubsportif.presences.repository.ClubRepository;
import jakarta.mail.Address;
import jakarta.mail.BodyPart;
import jakarta.mail.Flags;
import jakarta.mail.Folder;
import jakarta.mail.Message;
import jakarta.mail.Multipart;
import jakarta.mail.Session;
import jakarta.mail.Store;
import jakarta.mail.internet.InternetAddress;
import jakarta.mail.search.FlagTerm;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Properties;

/**
 * La releve de la boite mail : les extraits arrivent, l'application les inscrit.
 *
 * <h2>Une boite mail est une porte ouverte</h2>
 * N'importe qui connaissant l'adresse peut y deposer un fichier. Trois verrous,
 * et aucun n'est facultatif :
 * <ol>
 *   <li><strong>L'expediteur doit etre autorise.</strong> Sans liste
 *       d'expediteurs, la releve ne traite rien du tout et le dit. Une liste
 *       vide qui laisserait tout passer serait le pire des defauts : celui qui
 *       a l'air de marcher.</li>
 *   <li><strong>Le fichier doit designer son club.</strong> C'est l'IBAN du
 *       club, trouve dans le fichier, qui decide ou la ligne atterrit — pas
 *       l'expediteur, pas l'objet du message.</li>
 *   <li><strong>Rien n'est ecrase.</strong> L'empreinte de chaque ligne
 *       protege des doublons comme pour un depot manuel, et chaque extrait
 *       garde le nom de son expediteur.</li>
 * </ol>
 *
 * <h2>CODA seulement</h2>
 * Un CSV ne dit pas a qui appartient le compte : rien ne permettrait de choisir
 * le club, et deviner en placerait un jour les mouvements dans le mauvais
 * livre. Le CSV reste donc un depot manuel, ou c'est une personne qui choisit.
 */
@Service
public class BankMailboxService {

    private static final Logger log = LoggerFactory.getLogger(BankMailboxService.class);

    /** Un extrait CODA pese quelques dizaines de kilooctets. */
    private static final int MAX_PIECE_JOINTE = 4 * 1024 * 1024;

    /** Au-dela, on s'arrete : une boite qui deborde se regarde avant de se vider. */
    private static final int MAX_MESSAGES = 25;

    private final AppProperties properties;
    private final ClubRepository clubs;
    private final BankImportService imports;

    /** Le compte rendu de la derniere releve, pour l'ecran. */
    private volatile Rapport dernier;

    public BankMailboxService(AppProperties properties,
                              ClubRepository clubs,
                              BankImportService imports) {
        this.properties = properties;
        this.clubs = clubs;
        this.imports = imports;
    }

    /** Ce qu'une releve a fait, ligne par ligne, tel qu'on le montre. */
    public record Rapport(Instant quand, int messages, int extraits, int lignes, List<String> notes) {

        public Instant getQuand() {
            return quand;
        }

        public int getMessages() {
            return messages;
        }

        public int getExtraits() {
            return extraits;
        }

        public int getLignes() {
            return lignes;
        }

        public List<String> getNotes() {
            return notes;
        }
    }

    public boolean isConfiguree() {
        return properties.getBankMail().isEnabled();
    }

    /** Configuree, mais sans expediteur autorise : elle ne traitera rien. */
    public boolean isSansExpediteur() {
        return properties.getBankMail().isSansExpediteur();
    }

    public Rapport getDernier() {
        return dernier;
    }

    /**
     * Releve la boite et inscrit ce qui s'y trouve.
     *
     * <p>Ne leve jamais : une boite injoignable est un incident d'exploitation,
     * pas une panne de l'application. Tout ce qui s'est passe est dans le
     * rapport, et le rapport est a l'ecran.</p>
     */
    public synchronized Rapport relever() {
        AppProperties.BankMail config = properties.getBankMail();
        List<String> notes = new ArrayList<>();

        if (!config.isEnabled()) {
            return retenir(new Rapport(Instant.now(), 0, 0, 0,
                    List.of("La releve n'est pas configuree sur ce serveur.")));
        }
        if (config.isSansExpediteur()) {
            // Volontairement inerte : mieux vaut ne rien faire que d'accepter
            // un fichier de n'importe qui.
            return retenir(new Rapport(Instant.now(), 0, 0, 0,
                    List.of("Aucun expediteur autorise : rien n'est traite. "
                            + "Renseignez BANK_MAIL_SENDERS.")));
        }

        List<String> autorises = config.expediteursAutorises();
        int messages = 0;
        int extraits = 0;
        int lignes = 0;

        Properties parametres = new Properties();
        parametres.put("mail.store.protocol", "imaps");
        parametres.put("mail.imaps.ssl.enable", "true");
        parametres.put("mail.imaps.connectiontimeout", "20000");
        parametres.put("mail.imaps.timeout", "30000");

        Store store = null;
        Folder dossier = null;
        try {
            Session session = Session.getInstance(parametres);
            store = session.getStore("imaps");
            store.connect(config.getHost(), config.getPort(), config.getUser(), config.getPassword());

            dossier = store.getFolder(config.getFolder());
            dossier.open(Folder.READ_WRITE);

            Message[] nouveaux = dossier.search(new FlagTerm(new Flags(Flags.Flag.SEEN), false));
            for (Message message : nouveaux) {
                if (messages >= MAX_MESSAGES) {
                    notes.add("Plus de " + MAX_MESSAGES + " messages en attente : "
                            + "la releve s'arrete la et reprendra a la prochaine.");
                    break;
                }
                messages++;

                String expediteur = expediteur(message);
                if (!autorise(expediteur, autorises)) {
                    // Marque comme lu pour ne pas le reexaminer chaque nuit,
                    // mais rien n'est importe et la note le dit.
                    message.setFlag(Flags.Flag.SEEN, true);
                    notes.add("Message de « " + expediteur + " » ignore : expediteur non autorise.");
                    continue;
                }

                int avant = extraits;
                for (PieceJointe piece : piecesJointes(message)) {
                    Resultat resultat = traiter(piece, expediteur, notes);
                    if (resultat != null) {
                        extraits++;
                        lignes += resultat.lignes();
                    }
                }
                if (extraits == avant) {
                    notes.add("Message de « " + expediteur + " » : aucune piece jointe exploitable.");
                }
                message.setFlag(Flags.Flag.SEEN, true);
            }

        } catch (Exception e) {
            // Y compris les erreurs d'authentification : le message va au
            // journal, jamais a l'ecran, et ne contient pas le mot de passe.
            log.error("Releve de la boite mail bancaire en echec", e);
            notes.add("La boite n'a pas pu etre relevee. Verifiez l'adresse, le port et "
                    + "le mot de passe d'application.");
        } finally {
            fermer(dossier, store);
        }

        if (notes.isEmpty() && extraits == 0) {
            notes.add("Rien de nouveau dans la boite.");
        }
        Rapport rapport = new Rapport(Instant.now(), messages, extraits, lignes, notes);
        log.info("Releve bancaire : {} message(s), {} extrait(s), {} ligne(s)", messages, extraits, lignes);
        return retenir(rapport);
    }

    // ------------------------------------------------------------ une piece

    private record PieceJointe(String nom, byte[] octets) {
    }

    private record Resultat(int lignes) {
    }

    /**
     * Inscrit une piece jointe, si elle est un CODA et si elle designe un club.
     *
     * @return null quand la piece n'a pas ete inscrite ; la note dit pourquoi
     */
    private Resultat traiter(PieceJointe piece, String expediteur, List<String> notes) {
        String contenu;
        try {
            contenu = imports.texte(piece.octets());
        } catch (RuntimeException e) {
            notes.add("« " + piece.nom() + " » n'a pas pu etre lu.");
            return null;
        }

        Club club = clubDe(contenu);
        if (club == null) {
            // Le cas le plus probable, et le plus utile a nommer : l'IBAN du
            // club n'est pas renseigne sur sa fiche.
            notes.add("« " + piece.nom() + " » ignore : aucun club ne correspond au compte de ce fichier. "
                    + "Renseignez l'IBAN du club sur sa fiche.");
            return null;
        }

        try {
            BankImportService.Resultat resultat = imports.inscrire(club, contenu, StatementFormat.CODA,
                    imports.nomPropre(piece.nom(), StatementFormat.CODA),
                    StatementSource.BOITE_MAIL, expediteur, null);

            notes.add("« " + piece.nom() + " » → " + club.getName() + " : "
                    + resultat.inscrits() + " ligne(s)"
                    + (resultat.doublons() == 0 ? "." : ", " + resultat.doublons() + " deja presente(s)."));
            return new Resultat(resultat.inscrits());

        } catch (BankImportService.ImportException e) {
            notes.add("« " + piece.nom() + " » refuse : " + e.getMessage());
            return null;
        } catch (RuntimeException e) {
            log.error("Inscription de « {} » en echec", piece.nom(), e);
            notes.add("« " + piece.nom() + " » n'a pas pu etre inscrit.");
            return null;
        }
    }

    /**
     * Le club dont l'IBAN figure dans le fichier.
     *
     * <h2>Pourquoi on cherche dans tout le fichier</h2>
     * Le compte du titulaire vit a une position precise de l'enregistrement
     * d'ouverture. S'y fier obligerait a coder une position de plus, sur un
     * enregistrement que le reste du lecteur n'utilise pas — une position de
     * plus a se tromper, pour une seule valeur. Chercher l'IBAN dans le fichier
     * entier donne le meme resultat sans dependre d'aucun decalage.
     *
     * <p>Un IBAN de club qui figurerait comme contrepartie designerait... ce
     * meme club : le seul faux positif possible est un virement entre deux
     * comptes du club, et il tombe juste. Deux clubs trouves, en revanche,
     * n'est pas tranchable : on refuse.</p>
     */
    private Club clubDe(String contenu) {
        String plat = contenu.toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9]", "");
        Club trouve = null;

        for (Club club : clubs.findAll()) {
            String iban = club.getIban();
            if (iban == null || iban.isBlank()) {
                continue;
            }
            String cherche = iban.toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9]", "");
            if (!cherche.isEmpty() && plat.contains(cherche)) {
                if (trouve != null && !trouve.getId().equals(club.getId())) {
                    // Deux clubs dans le meme fichier : impossible a trancher,
                    // et se tromper de livre serait pire que ne rien faire.
                    return null;
                }
                trouve = club;
            }
        }
        return trouve;
    }

    // ---------------------------------------------------------- le message

    private String expediteur(Message message) {
        try {
            Address[] adresses = message.getFrom();
            if (adresses == null || adresses.length == 0) {
                return "(inconnu)";
            }
            if (adresses[0] instanceof InternetAddress adresse && adresse.getAddress() != null) {
                return adresse.getAddress().toLowerCase(Locale.ROOT);
            }
            return adresses[0].toString().toLowerCase(Locale.ROOT);
        } catch (Exception e) {
            return "(inconnu)";
        }
    }

    /** Une adresse exacte, ou un domaine entier ecrit « @exemple.be ». */
    private boolean autorise(String expediteur, List<String> autorises) {
        if (expediteur == null) {
            return false;
        }
        String adresse = expediteur.toLowerCase(Locale.ROOT);
        for (String motif : autorises) {
            if (motif.startsWith("@") ? adresse.endsWith(motif) : adresse.equals(motif)) {
                return true;
            }
        }
        return false;
    }

    /** Les pieces jointes qui ressemblent a un CODA. */
    private List<PieceJointe> piecesJointes(Message message) {
        List<PieceJointe> pieces = new ArrayList<>();
        try {
            Object contenu = message.getContent();
            if (contenu instanceof Multipart multipart) {
                for (int i = 0; i < multipart.getCount(); i++) {
                    ajouter(multipart.getBodyPart(i), pieces);
                }
            }
        } catch (Exception e) {
            log.warn("Message illisible pendant la releve bancaire", e);
        }
        return pieces;
    }

    private void ajouter(BodyPart partie, List<PieceJointe> pieces) throws Exception {
        // Une piece jointe peut elle-meme etre un multipart : les messages
        // transferes en sont pleins.
        if (partie.getContent() instanceof Multipart imbrique) {
            for (int i = 0; i < imbrique.getCount(); i++) {
                ajouter(imbrique.getBodyPart(i), pieces);
            }
            return;
        }

        String nom = partie.getFileName();
        if (nom == null || !ressembleAUnCoda(nom)) {
            return;
        }
        if (partie.getSize() > MAX_PIECE_JOINTE) {
            return;
        }

        try (InputStream flux = partie.getInputStream()) {
            ByteArrayOutputStream sortie = new ByteArrayOutputStream();
            byte[] tampon = new byte[8192];
            int lu;
            int total = 0;
            while ((lu = flux.read(tampon)) > 0) {
                total += lu;
                if (total > MAX_PIECE_JOINTE) {
                    return;
                }
                sortie.write(tampon, 0, lu);
            }
            pieces.add(new PieceJointe(nom, sortie.toByteArray()));
        }
    }

    /**
     * Le nom de fichier, faute de mieux. Les banques n'annoncent pas un type
     * MIME utile pour un CODA — c'est « application/octet-stream » ou rien —
     * et le lecteur, lui, refusera proprement ce qui n'est pas un CODA.
     */
    private boolean ressembleAUnCoda(String nom) {
        String minuscules = nom.toLowerCase(Locale.ROOT);
        return minuscules.endsWith(".cod") || minuscules.endsWith(".coda")
                || minuscules.endsWith(".txt") || minuscules.endsWith(".dat");
    }

    private void fermer(Folder dossier, Store store) {
        try {
            if (dossier != null && dossier.isOpen()) {
                dossier.close(false);
            }
        } catch (Exception e) {
            log.debug("Fermeture du dossier IMAP", e);
        }
        try {
            if (store != null && store.isConnected()) {
                store.close();
            }
        } catch (Exception e) {
            log.debug("Fermeture de la connexion IMAP", e);
        }
    }

    private Rapport retenir(Rapport rapport) {
        this.dernier = rapport;
        return rapport;
    }
}
