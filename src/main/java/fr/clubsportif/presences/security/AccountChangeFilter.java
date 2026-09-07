package fr.clubsportif.presences.security;

import fr.clubsportif.presences.service.AccountJournal;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * Applique en cours de session les changements decides par un administrateur.
 *
 * A la connexion, le role, le club, le groupe et l'etat actif du moniteur sont
 * figes dans la session ({@link MonitorPrincipal}). Sans ce filtre, une
 * promotion, une retrogradation, un changement de groupe ou une desactivation
 * ne prendrait effet qu'a la reconnexion suivante — y compris pour les
 * decisions de securite, puisque {@link AccessGuard} et les regles d'URL lisent
 * cet instantane.
 *
 * A chaque requete, le filtre recharge le moniteur et :
 *   - deconnecte immediatement si le compte a disparu ou a ete desactive ;
 *   - remplace le principal en session si un droit a change, puis depose un
 *     message qui sera affiche sur la page suivante.
 *
 * Il doit s'executer AVANT l'autorisation, pour que les regles d'URL
 * s'appliquent au nouveau role et non a l'ancien.
 */
public class AccountChangeFilter extends OncePerRequestFilter {

    private static final Logger log = LoggerFactory.getLogger(AccountChangeFilter.class);

    /** Message a afficher a l'utilisateur, depose en session par ce filtre. */
    public static final String NOTICE_ATTRIBUTE = "accountChangeNotice";

    /**
     * Marqueur depose par le changement de club actif. Le club, le groupe et le
     * role changent alors legitimement, a l'initiative du moniteur lui-meme : le
     * filtre rafraichit le principal sans rien annoncer ni consigner, sinon la
     * bascule ressemblerait a une decision d'administrateur.
     */
    public static final String SELF_SWITCH_ATTRIBUTE = "accountSelfSwitch";

    private static final String[] IGNORED_PREFIXES = {
            "/css/", "/js/", "/img/", "/icons/", "/h2"
    };

    private final MonitorUserDetailsService userDetailsService;
    private final AccountJournal journal;
    private final SecurityContextRepository contextRepository = new HttpSessionSecurityContextRepository();

    public AccountChangeFilter(MonitorUserDetailsService userDetailsService, AccountJournal journal) {
        this.userDetailsService = userDetailsService;
        this.journal = journal;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String path = request.getServletPath();
        if (path == null) {
            return false;
        }
        for (String prefix : IGNORED_PREFIXES) {
            if (path.startsWith(prefix)) {
                return true;
            }
        }
        return path.equals("/deconnexion")
                || path.equals("/sw.js")
                || path.equals("/manifest.webmanifest")
                || path.equals("/favicon.ico");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {

        MonitorPrincipal current = currentPrincipal();
        if (current == null) {
            chain.doFilter(request, response);
            return;
        }

        Optional<MonitorPrincipal> reloaded = userDetailsService.loadPrincipalById(current.getId());

        if (reloaded.isEmpty()) {
            // Compte supprime ou desactive : la session est close sans attendre.
            log.info("Compte {} desactive ou supprime pendant sa session : deconnexion", current.getEmail());
            endSession(request);
            response.sendRedirect(request.getContextPath() + "/login?desactive");
            return;
        }

        MonitorPrincipal fresh = reloaded.get();

        if (outdated(current, fresh)) {
            replacePrincipal(request, response, fresh);

            if (consumeSelfSwitch(request)) {
                chain.doFilter(request, response);
                return;
            }

            // Seuls les changements de droits meritent d'etre annonces. Quand le
            // moniteur vient de modifier son propre nom ou sa photo, le principal
            // est rafraichi en silence : il sait deja ce qu'il a fait.
            List<String> changes = describeChanges(current, fresh);
            if (!changes.isEmpty()) {
                request.getSession().setAttribute(NOTICE_ATTRIBUTE, String.join(" ", changes));
                log.info("Droits mis a jour en session pour {} : {}", fresh.getEmail(), String.join(" ", changes));
                // Le bandeau disparait a la page suivante ; le journal, lui, reste
                // consultable sur le profil.
                changes.forEach(change -> journal.recordAdmin(fresh.getId(), change));
            }
        }

        chain.doFilter(request, response);
    }

    /**
     * L'instantane de session ne correspond plus a la base. Couvre les droits,
     * mais aussi l'identite affichee : sans cela, un moniteur qui modifie son
     * nom ou sa photo continuerait a voir les anciens dans la barre du haut
     * jusqu'a sa prochaine connexion.
     */
    /**
     * <p>La derniere comparaison porte sur la liste complete des appartenances,
     * et elle a longtemps manque. Toutes les autres decrivent le club
     * <strong>affiche</strong> ; or c'est la liste, et elle seule, que lit
     * {@code AccessGuard} pour decider ce qu'une personne peut faire dans
     * chacun de ses clubs. Retirer a quelqu'un l'administration d'un club qui
     * n'etait pas celui affiche ne changeait donc rien a sa session — jusqu'a
     * trente jours avec le « se souvenir de moi ». Les appartenances etant des
     * records, l'egalite de liste compare bien leur contenu.</p>
     */
    private boolean outdated(MonitorPrincipal before, MonitorPrincipal after) {
        return before.getRole() != after.getRole()
                || !Objects.equals(before.getClubId(), after.getClubId())
                || !Objects.equals(before.getGroupId(), after.getGroupId())
                || before.isGroupResponsible() != after.isGroupResponsible()
                || !Objects.equals(before.getEmail(), after.getEmail())
                || !Objects.equals(before.getFullName(), after.getFullName())
                || before.isStatsAllGroups() != after.isStatsAllGroups()
                || !Objects.equals(before.getPhotoVersion(), after.getPhotoVersion())
                // Le module ouvert. Il ne donne aucun droit, et pourtant il doit
                // figurer ici : sans lui, une bascule de module ne rendrait pas
                // le principal perime, le marqueur de bascule volontaire ne
                // serait jamais consomme, et il etoufferait le prochain vrai
                // changement de droits — celui-la, qu'il faut annoncer.
                || before.getActiveModule() != after.getActiveModule()
                || !Objects.equals(before.getClubs(), after.getClubs());
    }

    private MonitorPrincipal currentPrincipal() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !authentication.isAuthenticated()) {
            return null;
        }
        return authentication.getPrincipal() instanceof MonitorPrincipal principal ? principal : null;
    }

    /**
     * Remplace le principal dans le contexte de securite et dans la session, de
     * sorte que les autorisations de cette requete utilisent deja les nouveaux
     * droits.
     */
    private void replacePrincipal(HttpServletRequest request, HttpServletResponse response, MonitorPrincipal fresh) {
        Authentication previous = SecurityContextHolder.getContext().getAuthentication();

        UsernamePasswordAuthenticationToken token =
                new UsernamePasswordAuthenticationToken(fresh, previous.getCredentials(), fresh.getAuthorities());
        token.setDetails(previous.getDetails());

        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(token);
        SecurityContextHolder.setContext(context);
        contextRepository.saveContext(context, request, response);
    }

    /** Le moniteur a change de club lui-meme : rien a lui annoncer. */
    private boolean consumeSelfSwitch(HttpServletRequest request) {
        HttpSession session = request.getSession(false);
        if (session == null || session.getAttribute(SELF_SWITCH_ATTRIBUTE) == null) {
            return false;
        }
        session.removeAttribute(SELF_SWITCH_ATTRIBUTE);
        return true;
    }

    private void endSession(HttpServletRequest request) {
        SecurityContextHolder.clearContext();
        HttpSession session = request.getSession(false);
        if (session != null) {
            session.invalidate();
        }
    }

    /**
     * Traduit l'ecart entre l'ancien et le nouveau principal en phrases lisibles.
     * Une liste vide signifie qu'aucun droit n'a bouge.
     */
    private List<String> describeChanges(MonitorPrincipal before, MonitorPrincipal after) {
        List<String> changes = new ArrayList<>();

        if (before.getRole() != after.getRole()) {
            changes.add("Vos droits ont change : vous etes desormais "
                    + after.getRole().getLabel().toLowerCase() + ".");
        }

        if (!Objects.equals(before.getClubId(), after.getClubId())) {
            changes.add(after.getClubName() == null
                    ? "Vous n'etes plus rattache a un club."
                    : "Vous etes maintenant rattache au club " + after.getClubName() + ".");
        }

        if (!Objects.equals(before.getGroupId(), after.getGroupId())) {
            changes.add(after.getGroupName() == null
                    ? "Vous n'etes plus rattache a un groupe."
                    : "Vous suivez maintenant le groupe " + after.getGroupName() + ".");
        }

        if (before.isGroupResponsible() != after.isGroupResponsible()) {
            changes.add(after.isGroupResponsible()
                    ? "Vous etes desormais le moniteur responsable de votre groupe : les alertes d'absences vous seront adressees."
                    : "Vous n'etes plus le moniteur responsable de votre groupe.");
        }

        if (before.isStatsAllGroups() != after.isStatsAllGroups()) {
            changes.add(after.isStatsAllGroups()
                    ? "Vous avez desormais acces aux statistiques de tous les groupes."
                    : "Votre acces aux statistiques est de nouveau limite a votre groupe.");
        }

        return changes;
    }
}
