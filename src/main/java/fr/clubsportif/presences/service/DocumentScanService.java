package fr.clubsportif.presences.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import fr.clubsportif.presences.config.AppProperties;
import fr.clubsportif.presences.domain.CashCategory;
import fr.clubsportif.presences.domain.CashDirection;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDate;
import java.util.Base64;
import java.util.Locale;

/**
 * Lecture d'une piece justificative par l'API Claude.
 *
 * <h2>Elle propose, elle ne decide pas</h2>
 * Le resultat remplit le formulaire, et rien d'autre : la personne relit,
 * corrige, puis enregistre. Une facture mal lue et acceptee en silence serait
 * pire qu'une saisie manuelle — l'erreur se decouvrirait au controle, un an
 * plus tard, sans que personne se souvienne d'ou elle vient. C'est aussi ce qui
 * autorise un modele rapide et bon marche : il y a un relecteur humain, et il
 * est prevu.
 *
 * <h2>Sans dependance ajoutee</h2>
 * L'appel passe par le {@link HttpClient} du JDK et le Jackson que Spring Boot
 * embarque deja. Un SDK de plus, c'est une version de plus a suivre pour trois
 * champs JSON.
 *
 * <h2>Elle est facultative</h2>
 * Sans cle d'API, la fonction n'existe pas : le bouton disparait de l'ecran et
 * la route repond qu'elle n'est pas configuree. Une comptabilite ne doit pas
 * s'arreter parce qu'un service tiers est indisponible.
 */
@Service
public class DocumentScanService {

    private static final Logger log = LoggerFactory.getLogger(DocumentScanService.class);

    private static final String ENDPOINT = "https://api.anthropic.com/v1/messages";
    private static final String VERSION = "2023-06-01";

    /**
     * Ce qu'on demande au modele.
     *
     * <p>Deux exigences portent tout le reste : rendre <strong>du JSON et rien
     * d'autre</strong>, et rendre {@code null} plutot que de deviner. Un modele
     * qui invente une date plausible est plus dangereux qu'un modele qui avoue
     * ne pas l'avoir vue : la premiere se recopie sans etre relue.</p>
     */
    private static final String CONSIGNE = """
            Tu lis une piece comptable belge (facture, ticket, note de frais, extrait).
            Reponds UNIQUEMENT par un objet JSON, sans texte autour et sans balises de code.

            Champs attendus :
              "sens"            : "RECETTE" si le club recoit de l'argent, "DEPENSE" s'il en sort
              "date"            : la date du document, au format AAAA-MM-JJ
              "montant"         : le total a payer, TVA comprise, en euros, avec un point decimal
              "contrepartie"    : le nom du fournisseur, du commercant ou du payeur
              "libelle"         : une phrase courte disant ce qui a ete achete ou paye
              "rubrique"        : une valeur parmi COTISATIONS, DONS_ET_LEGS, SUBSIDES,
                                  AUTRES_RECETTES, MARCHANDISES, REMUNERATIONS,
                                  SERVICES_ET_BIENS_DIVERS, AUTRES_DEPENSES
              "reference"       : le numero de la piece (numero de facture ou de ticket)
              "communication"   : la communication structuree belge, chiffres et separateurs compris
              "iban"            : l'IBAN de la contrepartie, sans espaces

            Regles :
              - Un champ que tu ne lis pas clairement vaut null. N'invente rien, jamais.
              - Le montant est toujours positif : c'est "sens" qui porte le signe.
              - La rubrique doit correspondre au sens : les quatre premieres sont des
                recettes, les quatre suivantes des depenses.
              - En cas d'hesitation sur la rubrique, choisis AUTRES_DEPENSES ou
                AUTRES_RECETTES plutot qu'une rubrique precise et fausse.
            """;

    private final AppProperties properties;
    private final ObjectMapper mapper = new ObjectMapper();
    private final HttpClient http;

    public DocumentScanService(AppProperties properties) {
        this.properties = properties;
        this.http = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(15))
                .build();
    }

    /** Erreur presentable : elle dit quoi faire, pas ce qui a plante. */
    public static class ScanException extends RuntimeException {
        public ScanException(String message) {
            super(message);
        }
    }

    public boolean isEnabled() {
        return properties.getScan().isEnabled();
    }

    /**
     * Ce que la piece semble dire. Tous les champs peuvent etre {@code null} :
     * c'est une proposition, pas un constat.
     */
    public record Proposition(String sens,
                              String date,
                              String montant,
                              String contrepartie,
                              String libelle,
                              String rubrique,
                              String reference,
                              String communication,
                              String iban) {
    }

    /**
     * Lit une piece deja validee par {@link CashDocumentService#lire}.
     *
     * @param contenu les octets et leur type, tels qu'ils seront stockes
     */
    public Proposition lire(CashDocumentService.Contenu contenu) {
        if (!isEnabled()) {
            throw new ScanException("La lecture automatique n'est pas configuree sur ce serveur.");
        }
        if (contenu == null) {
            throw new ScanException("Aucune piece a lire.");
        }

        String reponse = appeler(corps(contenu));
        return interpreter(reponse);
    }

    // ------------------------------------------------------------- l'appel

    private String corps(CashDocumentService.Contenu contenu) {
        ObjectNode racine = mapper.createObjectNode();
        racine.put("model", properties.getScan().getModel());
        racine.put("max_tokens", 1024);

        ArrayNode messages = racine.putArray("messages");
        ObjectNode message = messages.addObject();
        message.put("role", "user");

        ArrayNode blocs = message.putArray("content");

        // Un PDF et une image n'entrent pas par la meme porte de l'API : le
        // premier est un "document", la seconde une "image".
        ObjectNode piece = blocs.addObject();
        boolean pdf = "application/pdf".equalsIgnoreCase(contenu.contentType());
        piece.put("type", pdf ? "document" : "image");
        ObjectNode source = piece.putObject("source");
        source.put("type", "base64");
        source.put("media_type", contenu.contentType());
        source.put("data", Base64.getEncoder().encodeToString(contenu.octets()));

        ObjectNode consigne = blocs.addObject();
        consigne.put("type", "text");
        consigne.put("text", CONSIGNE);

        return racine.toString();
    }

    private String appeler(String corps) {
        HttpRequest requete = HttpRequest.newBuilder()
                .uri(URI.create(ENDPOINT))
                .timeout(Duration.ofSeconds(properties.getScan().getTimeoutSeconds()))
                .header("content-type", "application/json")
                .header("anthropic-version", VERSION)
                .header("x-api-key", properties.getScan().getApiKey())
                .POST(HttpRequest.BodyPublishers.ofString(corps, StandardCharsets.UTF_8))
                .build();

        HttpResponse<String> reponse;
        try {
            reponse = http.send(requete, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        } catch (java.io.IOException e) {
            throw new ScanException("Le service de lecture n'a pas repondu. Saisissez la piece a la main.");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new ScanException("La lecture a ete interrompue.");
        }

        if (reponse.statusCode() == 401 || reponse.statusCode() == 403) {
            // La cle est refusee. Le message le dit sans jamais montrer la cle.
            log.error("Lecture de piece refusee par l'API ({}) : cle invalide ou sans acces.",
                    reponse.statusCode());
            throw new ScanException("La cle de lecture automatique est refusee. Prevenez un administrateur.");
        }
        if (reponse.statusCode() == 404 || reponse.statusCode() == 400) {
            log.error("Lecture de piece refusee ({}) : {}", reponse.statusCode(), extraitErreur(reponse.body()));
            throw new ScanException("Le service de lecture a refuse la demande. "
                    + "Le modele configure n'existe peut-etre plus.");
        }
        if (reponse.statusCode() == 429) {
            throw new ScanException("Le service de lecture est momentanement sature. Reessayez dans un instant.");
        }
        if (reponse.statusCode() >= 300) {
            log.error("Lecture de piece en echec ({}) : {}", reponse.statusCode(), extraitErreur(reponse.body()));
            throw new ScanException("La lecture a echoue. Saisissez la piece a la main.");
        }
        return reponse.body();
    }

    // ------------------------------------------------------- l'interpretation

    /**
     * Extrait le JSON de la reponse.
     *
     * <p>Tolerant a dessein : un modele peut encadrer son JSON de balises de
     * code malgre la consigne. Ce qu'on ne tolere pas, c'est d'inventer a sa
     * place — un champ illisible reste vide, et la personne le remplira.</p>
     */
    private Proposition interpreter(String reponse) {
        String texte;
        try {
            JsonNode racine = mapper.readTree(reponse);
            texte = racine.path("content").path(0).path("text").asText("");
        } catch (Exception e) {
            throw new ScanException("La reponse du service de lecture est illisible.");
        }

        String json = texte.trim();
        int debut = json.indexOf('{');
        int fin = json.lastIndexOf('}');
        if (debut < 0 || fin <= debut) {
            throw new ScanException("La piece n'a pas pu etre interpretee. Saisissez-la a la main.");
        }
        json = json.substring(debut, fin + 1);

        JsonNode lu;
        try {
            lu = mapper.readTree(json);
        } catch (Exception e) {
            throw new ScanException("La piece n'a pas pu etre interpretee. Saisissez-la a la main.");
        }

        // Chaque valeur est verifiee ici, pas seulement recopiee : le modele
        // suit la consigne la plupart du temps, et « la plupart du temps » ne
        // suffit pas pour un champ qui ira en base.
        return new Proposition(
                sens(texte(lu, "sens")),
                date(texte(lu, "date")),
                montant(texte(lu, "montant")),
                borne(texte(lu, "contrepartie"), 120),
                borne(texte(lu, "libelle"), 200),
                rubrique(texte(lu, "rubrique"), sens(texte(lu, "sens"))),
                borne(texte(lu, "reference"), 80),
                borne(texte(lu, "communication"), 30),
                iban(texte(lu, "iban")));
    }

    private String texte(JsonNode noeud, String champ) {
        JsonNode valeur = noeud.path(champ);
        if (valeur.isMissingNode() || valeur.isNull()) {
            return null;
        }
        String lu = valeur.asText("").trim();
        return lu.isEmpty() || "null".equalsIgnoreCase(lu) ? null : lu;
    }

    private String sens(String lu) {
        if (lu == null) {
            return null;
        }
        String majuscules = lu.toUpperCase(Locale.ROOT);
        for (CashDirection direction : CashDirection.values()) {
            if (direction.name().equals(majuscules)) {
                return direction.name();
            }
        }
        return null;
    }

    /** Une date qui n'est pas une date ne remplit pas le champ. */
    private String date(String lu) {
        if (lu == null) {
            return null;
        }
        try {
            LocalDate date = LocalDate.parse(lu.trim());
            // Une facture d'il y a vingt ans ou de l'an prochain trahit une
            // lecture ratee plus surement qu'une piece authentique.
            int annee = date.getYear();
            int courante = LocalDate.now().getYear();
            return annee < courante - 10 || annee > courante + 1 ? null : date.toString();
        } catch (RuntimeException e) {
            return null;
        }
    }

    /** Rendu avec la virgule : c'est ce que le formulaire attend. */
    private String montant(String lu) {
        if (lu == null) {
            return null;
        }
        String propre = lu.replaceAll("[\\s\\u00A0\\u20AC]", "").replace("EUR", "").replace(',', '.');
        if (!propre.matches("\\d+(\\.\\d{1,2})?")) {
            return null;
        }
        return propre.replace('.', ',');
    }

    /** Une rubrique du mauvais sens est une rubrique fausse : on n'en propose aucune. */
    private String rubrique(String lu, String sens) {
        if (lu == null) {
            return null;
        }
        CashCategory rubrique = CashCategory.parse(lu.toUpperCase(Locale.ROOT));
        if (rubrique == null) {
            return null;
        }
        if (sens != null && !rubrique.getDirection().name().equals(sens)) {
            return null;
        }
        return rubrique.name();
    }

    /** Un IBAN belge fait 16 caracteres ; les autres vont jusqu'a 34. */
    private String iban(String lu) {
        if (lu == null) {
            return null;
        }
        String propre = lu.replaceAll("[\\s\\u00A0-]", "").toUpperCase(Locale.ROOT);
        return propre.matches("[A-Z]{2}\\d{2}[A-Z0-9]{10,30}") ? propre : null;
    }

    private String borne(String lu, int taille) {
        if (lu == null) {
            return null;
        }
        String propre = lu.replaceAll("[\\p{Cntrl}]", " ").replaceAll("\\s+", " ").trim();
        if (propre.isEmpty()) {
            return null;
        }
        return propre.length() <= taille ? propre : propre.substring(0, taille);
    }

    /** Le message d'erreur de l'API, pour le journal — jamais pour l'ecran. */
    private String extraitErreur(String corps) {
        try {
            return mapper.readTree(corps).path("error").path("message").asText(corps);
        } catch (Exception e) {
            return corps == null || corps.length() < 300 ? corps : corps.substring(0, 300);
        }
    }
}
