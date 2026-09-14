package fr.clubsportif.presences.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import fr.clubsportif.presences.config.AppProperties;
import fr.clubsportif.presences.domain.Monitor;
import fr.clubsportif.presences.domain.Student;
import fr.clubsportif.presences.domain.TrainingGroup;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Service;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;

/**
 * Envoi des e-mails transactionnels.
 *
 * Deux voies possibles, dans cet ordre :
 *  1. l'API HTTP de Brevo (si app.mail.api-key est renseigne) — c'est la voie
 *     recommandee en production : elle passe par HTTPS (443), le seul port
 *     qu'aucun hebergeur ne bloque. Render, par exemple, bloque les ports SMTP
 *     25, 465 et 587 sur ses services gratuits ;
 *  2. le SMTP classique (JavaMailSender), conserve pour un serveur local ou un
 *     hebergeur qui laisse sortir le SMTP.
 *
 * Quand app.mail.enabled=false, rien n'est envoye : les messages sont ecrits
 * dans les logs, ce qui garde l'application utilisable en developpement.
 */
@Service
public class MailService {

    private static final Logger log = LoggerFactory.getLogger(MailService.class);

    private static final String BREVO_ENDPOINT = "https://api.brevo.com/v3/smtp/email";

    /** Delais courts et explicites : un fournisseur injoignable ne doit pas bloquer une requete web. */
    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(10);
    private static final Duration REQUEST_TIMEOUT = Duration.ofSeconds(15);

    private final ObjectProvider<JavaMailSender> mailSenderProvider;
    private final AppProperties properties;
    private final MailReceipts receipts;
    private final ObjectMapper objectMapper = new ObjectMapper();
    private final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(CONNECT_TIMEOUT)
            .build();

    public MailService(ObjectProvider<JavaMailSender> mailSenderProvider,
                       AppProperties properties,
                       MailReceipts receipts) {
        this.mailSenderProvider = mailSenderProvider;
        this.properties = properties;
        this.receipts = receipts;
    }

    /** Issue d'un envoi. SIMULATED : l'envoi est desactive, le message part dans les journaux. */
    public enum Outcome {
        SENT, SIMULATED, FAILED
    }

    public void sendInvitation(Monitor monitor, String token) {
        String link = properties.getBaseUrl() + "/inscription/" + token;
        String body = """
                Bonjour %s,

                Vous avez ete ajoute comme moniteur du club %s.
                Choisissez votre mot de passe pour activer votre compte :

                %s

                Ce lien est personnel. S'il a expire, demandez a un administrateur de vous en renvoyer un.

                L'application Presences
                """.formatted(monitor.getFirstName(), clubName(monitor), link);
        send(monitor.getEmail(), "Activez votre compte moniteur", body);
    }

    public void sendPasswordReset(Monitor monitor, String token) {
        String link = properties.getBaseUrl() + "/reinitialisation/" + token;
        String body = """
                Bonjour %s,

                Une reinitialisation de mot de passe a ete demandee pour votre compte.
                Si vous en etes a l'origine, suivez ce lien :

                %s

                Sinon, ignorez ce message : votre mot de passe reste inchange.

                L'application Presences
                """.formatted(monitor.getFirstName(), link);
        // Discret : confirmer l'envoi revelerait qu'un compte existe pour cette adresse.
        send(monitor.getEmail(), "Reinitialisation de votre mot de passe", body, false);
    }

    /**
     * Alerte envoyee aux personnes definies dans l'administration quand un eleve
     * cumule des absences.
     */
    public void sendRepeatedAbsenceAlert(List<String> recipients, Student student, TrainingGroup group, int absences) {
        if (recipients == null || recipients.isEmpty()) {
            log.info("Alerte absences repetees pour {} : aucun destinataire configure", student.getFullName());
            return;
        }
        String contact = student.isContactComplete()
                ? """
                  Coordonnees connues :
                  - Responsable : %s
                  - Telephone : %s
                  - E-mail : %s
                  """.formatted(
                        blankToDash(student.getGuardianName()),
                        blankToDash(firstNonBlank(student.getGuardianPhone(), student.getStudentPhone())),
                        blankToDash(firstNonBlank(student.getGuardianEmail(), student.getStudentEmail())))
                : "Attention : aucune coordonnee de contact n'est renseignee pour cet eleve. "
                  + "Le moniteur responsable doit les completer dans l'application.";

        String body = """
                %s (groupe %s) n'a pas ete present lors des %d dernieres seances.

                %s

                Ouvrez l'application pour consulter la fiche de l'eleve et signaler que la famille a ete contactee.

                L'application Presences
                """.formatted(student.getFullName(), group.getName(), absences, contact);

        for (String recipient : recipients) {
            send(recipient, "Eleve a contacter : " + student.getFullName(), body);
        }
    }

    public void sendMonitorAbsenceNotice(String recipient, Monitor monitor, TrainingGroup group, String date, String reason) {
        String body = """
                %s a declare son absence pour la seance du %s (groupe %s).

                Motif indique : %s

                Ouvrez l'application pour organiser un remplacement.

                L'application Presences
                """.formatted(monitor.getFullName(), date, group.getName(), blankToDash(reason));
        send(recipient, "Absence declaree : " + monitor.getFullName(), body);
    }

    /**
     * Demande de rattachement emise par un moniteur sans groupe. Le destinataire
     * a tout ce qu'il faut pour agir sans avoir a rechercher qui a ecrit.
     */
    public void sendAssignmentRequest(Monitor requester, List<String> recipients, String note) {
        if (recipients == null || recipients.isEmpty()) {
            log.warn("Demande de rattachement de {} : aucun administrateur a prevenir", requester.getEmail());
            return;
        }
        String body = """
                %s (%s) n'est rattache a aucun groupe et demande a l'etre.

                Telephone : %s
                Club actuel : %s

                Message laisse par le moniteur :
                %s

                Ouvrez Administration > Moniteurs pour lui attribuer un club et un groupe.

                L'application Presences
                """.formatted(
                requester.getFullName(),
                requester.getEmail(),
                blankToDash(requester.getPhone()),
                requester.getClub() == null ? "aucun" : requester.getClub().getName(),
                blankToDash(note));

        for (String recipient : recipients) {
            send(recipient, "Demande de rattachement : " + requester.getFullName(), body);
        }
    }

    private Outcome send(String to, String subject, String body) {
        return send(to, subject, body, true);
    }

    /**
     * @param announce faux pour un envoi qui ne doit pas etre confirme a l'ecran.
     *                 Cas unique : la reinitialisation de mot de passe, ou annoncer
     *                 l'envoi revelerait qu'un compte existe pour cette adresse.
     */
    private Outcome send(String to, String subject, String body, boolean announce) {
        if (to == null || to.isBlank()) {
            return Outcome.FAILED;
        }
        Outcome outcome;
        if (!properties.getMail().isEnabled()) {
            log.info("[MAIL SIMULE] a={} sujet={}\n{}", to, subject, body);
            outcome = Outcome.SIMULATED;
        } else if (hasApiKey()) {
            outcome = sendViaBrevoApi(to, subject, body);
        } else {
            outcome = sendViaSmtp(to, subject, body);
        }
        if (announce) {
            receipts.record(outcome);
        }
        return outcome;
    }

    private boolean hasApiKey() {
        String key = properties.getMail().getApiKey();
        return key != null && !key.isBlank();
    }

    /** Envoi par l'API HTTP de Brevo (POST /v3/smtp/email). */
    private Outcome sendViaBrevoApi(String to, String subject, String body) {
        try {
            ObjectNode payload = objectMapper.createObjectNode();

            ObjectNode sender = payload.putObject("sender");
            sender.put("name", properties.getMail().getFromName());
            sender.put("email", properties.getMail().getFrom());

            ArrayNode recipients = payload.putArray("to");
            recipients.addObject().put("email", to);

            payload.put("subject", subject);
            payload.put("textContent", body);

            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(BREVO_ENDPOINT))
                    .timeout(REQUEST_TIMEOUT)
                    .header("api-key", properties.getMail().getApiKey())
                    .header("content-type", "application/json")
                    .header("accept", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(payload)))
                    .build();

            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());

            if (response.statusCode() / 100 == 2) {
                log.info("[MAIL] envoye a {} via l'API Brevo : {}", to, subject);
                return Outcome.SENT;
            } else {
                // La reponse de Brevo contient le motif exact (cle invalide, expediteur non verifie...).
                log.error("[MAIL] l'API Brevo a refuse l'envoi a {} (HTTP {}) : {}",
                        to, response.statusCode(), response.body());
            }
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            log.error("[MAIL] envoi interrompu pour {}", to);
        } catch (Exception ex) {
            // Un echec d'envoi ne doit jamais faire echouer l'action metier.
            log.error("[MAIL] echec d'envoi a {} via l'API Brevo : {}", to, ex.getMessage());
        }
        return Outcome.FAILED;
    }

    /** Envoi SMTP classique, utilise quand aucune cle d'API n'est configuree. */
    private Outcome sendViaSmtp(String to, String subject, String body) {
        JavaMailSender sender = mailSenderProvider.getIfAvailable();
        if (sender == null) {
            log.warn("[MAIL] app.mail.enabled=true mais ni cle d'API ni JavaMailSender configures. Message non envoye a {}", to);
            return Outcome.FAILED;
        }
        try {
            SimpleMailMessage message = new SimpleMailMessage();
            message.setFrom(properties.getMail().getFrom());
            message.setTo(to);
            message.setSubject(subject);
            message.setText(body);
            sender.send(message);
            log.info("[MAIL] envoye a {} par SMTP : {}", to, subject);
            return Outcome.SENT;
        } catch (Exception ex) {
            log.error("[MAIL] echec d'envoi SMTP a {} : {}", to, ex.getMessage());
        }
        return Outcome.FAILED;
    }

    /**
     * Previent l'auteur d'un sondage qu'une reponse vient d'arriver.
     *
     * <h2>Ce que l'e-mail ne dit pas</h2>
     * Jamais le contenu des reponses, et jamais le nom du repondant sur un
     * sondage anonyme. L'anonymat se joue au stockage — aucun auteur n'y est
     * ecrit — mais une notification bavarde le defairait par la porte de
     * derriere : « Untel vient de repondre » a 20h03, suivi d'une seule reponse
     * dans les resultats, et l'anonymat n'existe plus. L'appelant ne transmet
     * donc un nom que lorsque le sondage est nominatif ; ici, on se contente de
     * l'afficher s'il vient.
     *
     * <p>Le compte des reponses est joint : c'est ce qu'on veut savoir en
     * ouvrant le message, et cela evite d'ouvrir l'application pour rien.</p>
     */
    public void sendSurveyAnswer(String recipient, String surveyTitle, String repondant,
                                 long total, String lien) {
        if (recipient == null || recipient.isBlank()) {
            return;
        }
        String qui = repondant == null || repondant.isBlank()
                ? "Une reponse vient d'arriver"
                : repondant + " vient de repondre";
        String body = """
                %s a votre sondage « %s ».

                Total des reponses a ce jour : %d.

                Les resultats et leur synthese : %s

                L'application Presences
                """.formatted(qui, surveyTitle, total, lien);
        send(recipient, "Nouvelle reponse : " + surveyTitle, body);
    }

    private String clubName(Monitor monitor) {
        return monitor.getClub() == null ? "" : monitor.getClub().getName();
    }

    private String blankToDash(String value) {
        return value == null || value.isBlank() ? "non renseigne" : value;
    }

    private String firstNonBlank(String a, String b) {
        if (a != null && !a.isBlank()) {
            return a;
        }
        return b;
    }
}
