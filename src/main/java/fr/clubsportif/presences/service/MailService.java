package fr.clubsportif.presences.service;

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

import java.util.List;

/**
 * Envoi des e-mails transactionnels. Quand aucun fournisseur SMTP n'est
 * configure (app.mail.enabled=false), les messages sont ecrits dans les logs :
 * l'application reste utilisable en developpement.
 */
@Service
public class MailService {

    private static final Logger log = LoggerFactory.getLogger(MailService.class);

    private final ObjectProvider<JavaMailSender> mailSenderProvider;
    private final AppProperties properties;

    public MailService(ObjectProvider<JavaMailSender> mailSenderProvider, AppProperties properties) {
        this.mailSenderProvider = mailSenderProvider;
        this.properties = properties;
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
        send(monitor.getEmail(), "Reinitialisation de votre mot de passe", body);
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

    private void send(String to, String subject, String body) {
        if (to == null || to.isBlank()) {
            return;
        }
        if (!properties.getMail().isEnabled()) {
            log.info("[MAIL SIMULE] a={} sujet={}\n{}", to, subject, body);
            return;
        }
        JavaMailSender sender = mailSenderProvider.getIfAvailable();
        if (sender == null) {
            log.warn("[MAIL] app.mail.enabled=true mais aucun JavaMailSender n'est configure. Message non envoye a {}", to);
            return;
        }
        try {
            SimpleMailMessage message = new SimpleMailMessage();
            message.setFrom(properties.getMail().getFrom());
            message.setTo(to);
            message.setSubject(subject);
            message.setText(body);
            sender.send(message);
            log.info("[MAIL] envoye a {} : {}", to, subject);
        } catch (Exception ex) {
            // Un echec d'envoi ne doit jamais faire echouer l'action metier.
            log.error("[MAIL] echec d'envoi a {} : {}", to, ex.getMessage());
        }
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
