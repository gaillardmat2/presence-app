package fr.clubsportif.presences.service;

import fr.clubsportif.presences.domain.InvitationToken;
import fr.clubsportif.presences.domain.Monitor;
import fr.clubsportif.presences.domain.PasswordResetToken;
import fr.clubsportif.presences.repository.InvitationTokenRepository;
import fr.clubsportif.presences.repository.MonitorRepository;
import fr.clubsportif.presences.repository.PasswordResetTokenRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.Optional;

/**
 * Cycle de vie d'un compte moniteur : lien d'inscription envoye depuis
 * l'administration, choix du mot de passe, mot de passe oublie.
 * Il n'existe aucune inscription libre.
 */
@Service
public class AccountService {

    private static final Logger log = LoggerFactory.getLogger(AccountService.class);
    private static final SecureRandom RANDOM = new SecureRandom();

    private final MonitorRepository monitorRepository;
    private final InvitationTokenRepository invitationRepository;
    private final PasswordResetTokenRepository resetRepository;
    private final PasswordEncoder passwordEncoder;
    private final MailService mailService;
    private final SettingsService settingsService;
    private final AccountJournal journal;

    public AccountService(MonitorRepository monitorRepository,
                          InvitationTokenRepository invitationRepository,
                          PasswordResetTokenRepository resetRepository,
                          PasswordEncoder passwordEncoder,
                          MailService mailService,
                          SettingsService settingsService,
                          AccountJournal journal) {
        this.monitorRepository = monitorRepository;
        this.invitationRepository = invitationRepository;
        this.resetRepository = resetRepository;
        this.passwordEncoder = passwordEncoder;
        this.mailService = mailService;
        this.settingsService = settingsService;
        this.journal = journal;
    }

    // ------------------------------------------------------------ invitation

    /** Cree un lien d'inscription et l'envoie par e-mail. */
    @Transactional
    public InvitationToken invite(Monitor monitor, Monitor author) {
        InvitationToken token = new InvitationToken();
        token.setToken(newToken());
        token.setMonitor(monitor);
        token.setCreatedBy(author);
        token.setExpiresAt(Instant.now().plus(settingsService.invitationValidityDays(), ChronoUnit.DAYS));
        invitationRepository.save(token);
        mailService.sendInvitation(monitor, token.getToken());
        log.info("Lien d'inscription genere pour {}", monitor.getEmail());
        return token;
    }

    @Transactional(readOnly = true)
    public Optional<InvitationToken> findUsableInvitation(String token) {
        return invitationRepository.findByToken(token).filter(InvitationToken::isUsable);
    }

    /** Activation du compte : le moniteur choisit son mot de passe. */
    @Transactional
    public boolean completeRegistration(String token, String rawPassword) {
        Optional<InvitationToken> found = invitationRepository.findByToken(token).filter(InvitationToken::isUsable);
        if (found.isEmpty()) {
            return false;
        }
        InvitationToken invitation = found.get();
        Monitor monitor = invitation.getMonitor();
        monitor.setPasswordHash(passwordEncoder.encode(rawPassword));
        monitor.setEnabled(true);
        monitorRepository.save(monitor);

        invitation.setUsedAt(Instant.now());
        invitationRepository.save(invitation);
        journal.recordOwn(monitor, "Vous avez active votre compte et choisi votre mot de passe.");
        log.info("Compte active pour {}", monitor.getEmail());
        return true;
    }

    // ------------------------------------------------------ mot de passe oublie

    /**
     * Demande de reinitialisation. Ne revele jamais si l'adresse existe :
     * la reponse affichee est la meme dans tous les cas.
     */
    @Transactional
    public void requestPasswordReset(String email) {
        Optional<Monitor> found = monitorRepository.findByEmailIgnoreCase(email == null ? "" : email.trim());
        if (found.isEmpty()) {
            log.info("Demande de reinitialisation pour une adresse inconnue : {}", email);
            return;
        }
        Monitor monitor = found.get();
        if (!monitor.isRegistered()) {
            // Compte jamais active : on renvoie plutot le lien d'inscription.
            invite(monitor, null);
            return;
        }
        PasswordResetToken token = new PasswordResetToken();
        token.setToken(newToken());
        token.setMonitor(monitor);
        token.setExpiresAt(Instant.now().plus(settingsService.resetValidityHours(), ChronoUnit.HOURS));
        resetRepository.save(token);
        mailService.sendPasswordReset(monitor, token.getToken());
    }

    @Transactional(readOnly = true)
    public Optional<PasswordResetToken> findUsableReset(String token) {
        return resetRepository.findByToken(token).filter(PasswordResetToken::isUsable);
    }

    @Transactional
    public boolean resetPassword(String token, String rawPassword) {
        Optional<PasswordResetToken> found = resetRepository.findByToken(token).filter(PasswordResetToken::isUsable);
        if (found.isEmpty()) {
            return false;
        }
        PasswordResetToken reset = found.get();
        Monitor monitor = reset.getMonitor();
        monitor.setPasswordHash(passwordEncoder.encode(rawPassword));
        monitorRepository.save(monitor);

        reset.setUsedAt(Instant.now());
        resetRepository.save(reset);
        journal.recordOwn(monitor, "Vous avez reinitialise votre mot de passe.");
        log.info("Mot de passe reinitialise pour {}", monitor.getEmail());
        return true;
    }

    // ---------------------------------------------------------------- outils

    private String newToken() {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }
}
