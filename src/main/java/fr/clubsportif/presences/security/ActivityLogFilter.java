package fr.clubsportif.presences.security;

import fr.clubsportif.presences.domain.ActivityLog;
import fr.clubsportif.presences.domain.Role;
import fr.clubsportif.presences.service.ActivityLogService;
import jakarta.servlet.DispatcherType;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

/**
 * Consigne les requetes metier et les erreurs dans le journal d'activite.
 *
 * <p>Apres la reponse :</p>
 * <ul>
 *   <li>statut &gt;= 400 ou exception : ligne d'erreur, avec le code HTTP — conservee
 *       lors de la purge du lundi ;</li>
 *   <li>sinon : interaction sans code HTTP — effacee le lundi suivant.</li>
 * </ul>
 *
 * <p>Ne journalise ni les assets statiques, ni le point de sante, ni les
 * dispatches internes ({@code FORWARD}/{@code ERROR}) pour eviter le bruit et
 * les doublons.</p>
 */
@Component
@Order(Ordered.LOWEST_PRECEDENCE)
public class ActivityLogFilter extends OncePerRequestFilter {

    private static final String[] IGNORED_PREFIXES = {
            "/css/", "/js/", "/img/", "/icons/", "/h2", "/docs/"
    };

    private static final String[] IGNORED_EXACT = {
            "/sante",
            "/sw.js",
            "/manifest.webmanifest",
            "/favicon.ico",
            "/hors-ligne",
            "/error"
    };

    private final ActivityLogService activityLogService;

    public ActivityLogFilter(ActivityLogService activityLogService) {
        this.activityLogService = activityLogService;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        if (request.getDispatcherType() != DispatcherType.REQUEST) {
            return true;
        }
        String path = request.getServletPath();
        if (path == null || path.isBlank()) {
            path = request.getRequestURI();
        }
        if (path == null) {
            return true;
        }
        for (String exact : IGNORED_EXACT) {
            if (path.equals(exact)) {
                return true;
            }
        }
        for (String prefix : IGNORED_PREFIXES) {
            if (path.startsWith(prefix)) {
                return true;
            }
        }
        return false;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {

        Exception caught = null;
        try {
            chain.doFilter(request, response);
        } catch (IOException | ServletException | RuntimeException e) {
            caught = e;
            throw e;
        } finally {
            consigner(request, response, caught);
        }
    }

    private void consigner(HttpServletRequest request, HttpServletResponse response, Exception caught) {
        try {
            int status = response.getStatus();
            boolean erreur = caught != null || status >= 400;

            Integer httpStatus = null;
            if (erreur) {
                if (caught != null && status < 400) {
                    httpStatus = HttpServletResponse.SC_INTERNAL_SERVER_ERROR;
                } else {
                    httpStatus = status;
                }
            }

            String method = request.getMethod();
            String path = cheminSur(request);
            String message = construireMessage(method, path, httpStatus, caught);

            Actor actor = acteurCourant();

            activityLogService.record(
                    erreur ? ActivityLog.Kind.ERREUR : ActivityLog.Kind.INTERACTION,
                    erreur,
                    message,
                    httpStatus,
                    method,
                    path,
                    actor.id(),
                    actor.role());
        } catch (RuntimeException e) {
            // Jamais faire echouer la requete pour le journal.
        }
    }

    private static String cheminSur(HttpServletRequest request) {
        String path = request.getServletPath();
        if (path == null || path.isBlank()) {
            path = request.getRequestURI();
        }
        // Pas de query string : elle peut porter un jeton de reinitialisation
        // ou d'inscription. Le chemin seul suffit a comprendre l'action.
        return ActivityLogService.tronquer(path, ActivityLogService.PATH_MAX);
    }

    private static String construireMessage(String method, String path, Integer status, Exception caught) {
        StringBuilder sb = new StringBuilder();
        if (method != null) {
            sb.append(method).append(' ');
        }
        sb.append(path == null ? "?" : path);
        if (status != null) {
            sb.append(" → ").append(status);
        }
        if (caught != null) {
            String detail = caught.getMessage();
            if (detail != null && !detail.isBlank()) {
                sb.append(" — ").append(ActivityLogService.tronquer(detail, 200));
            } else {
                sb.append(" — ").append(caught.getClass().getSimpleName());
            }
        }
        return ActivityLogService.tronquer(sb.toString(), ActivityLogService.MESSAGE_MAX);
    }

    private static Actor acteurCourant() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated() || auth.getPrincipal() == null) {
            return Actor.anonyme();
        }
        Object principal = auth.getPrincipal();
        if (principal instanceof MonitorPrincipal mp) {
            Role role = mp.getRole();
            return new Actor(mp.getId(), role == null ? null : role.name());
        }
        return Actor.anonyme();
    }

    private record Actor(Long id, String role) {
        static Actor anonyme() {
            return new Actor(null, null);
        }
    }
}
