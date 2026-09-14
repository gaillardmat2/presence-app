package fr.clubsportif.presences.web;

import fr.clubsportif.presences.domain.Alert;
import fr.clubsportif.presences.domain.AppModule;
import fr.clubsportif.presences.domain.Monitor;
import fr.clubsportif.presences.security.AccountChangeFilter;
import fr.clubsportif.presences.security.AccessGuard;
import fr.clubsportif.presences.security.CurrentUser;
import fr.clubsportif.presences.security.MonitorPrincipal;
import fr.clubsportif.presences.service.AccountJournal;
import fr.clubsportif.presences.service.AlertService;
import fr.clubsportif.presences.service.MailReceipts;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ModelAttribute;

import java.util.List;
import java.util.Optional;

/**
 * Alimente toutes les vues : moniteur connecte, compteur de notifications,
 * alertes a afficher en pop-up des l'ouverture de l'application, et message
 * signalant un changement de droits survenu pendant la session.
 */
@ControllerAdvice
public class GlobalModelAdvice {

    /**
     * Version des ressources statiques, fixee au demarrage.
     *
     * Le navigateur garde la feuille de style une heure : sans ce parametre
     * d'URL, une correction visuelle resterait invisible jusqu'a l'expiration du
     * cache, y compris apres un deploiement. Chaque demarrage change la valeur —
     * le cache tombe a la mise en ligne, et sert normalement entre deux.
     */
    private static final String ASSET_VERSION = Long.toString(System.currentTimeMillis() / 1000L);

    private final CurrentUser currentUser;
    private final AlertService alertService;
    private final AccountJournal journal;
    private final MailReceipts mailReceipts;
    private final AccessGuard guard;
    private final fr.clubsportif.presences.service.PrestationService prestations;

    public GlobalModelAdvice(CurrentUser currentUser,
                             AlertService alertService,
                             AccountJournal journal,
                             MailReceipts mailReceipts,
                             AccessGuard guard,
                             fr.clubsportif.presences.service.PrestationService prestations) {
        this.currentUser = currentUser;
        this.alertService = alertService;
        this.journal = journal;
        this.mailReceipts = mailReceipts;
        this.guard = guard;
        this.prestations = prestations;
    }

    /** Disponible sur toutes les pages, y compris avant la connexion. */
    @ModelAttribute("assetVersion")
    public String assetVersion() {
        return ASSET_VERSION;
    }

    /**
     * Les jours de la semaine en francais, pour le fragment des cases a cocher.
     *
     * <p>Le fragment appelait {@code T(TrainingDays).label(j)}. C'est licite
     * dans un {@code th:text} ordinaire, mais la fiche club vient de tomber en
     * 500 pour un {@code T(...)} place, lui, dans un argument de fragment — ou
     * l'acces aux classes statiques est interdit. Plutot que de garder dans le
     * meme fichier une construction dont la validite depend du contexte
     * d'evaluation, la table arrive par le modele : elle marche partout, et la
     * question ne se repose plus.</p>
     */
    /**
     * Les sept jours de la semaine, pour les cases d'un groupe.
     *
     * <p>Un groupe s'entraine n'importe quel jour ; la liste ne depend donc plus
     * du club. Elle est posee ici, comme {@code libellesJours}, plutot que
     * calculee dans chacun des trois chemins qui rendent la fiche d'un groupe —
     * c'est exactement l'oubli qui vide un ecran au retour d'une saisie
     * refusee.</p>
     */
    @ModelAttribute("tousLesJours")
    public java.util.List<java.time.DayOfWeek> tousLesJours() {
        return fr.clubsportif.presences.domain.TrainingDays.ALLOWED;
    }

    @ModelAttribute("libellesJours")
    public java.util.Map<java.time.DayOfWeek, String> libellesJours() {
        java.util.Map<java.time.DayOfWeek, String> libelles = new java.util.LinkedHashMap<>();
        for (java.time.DayOfWeek jour : fr.clubsportif.presences.domain.TrainingDays.ALLOWED) {
            libelles.put(jour, fr.clubsportif.presences.domain.TrainingDays.label(jour));
        }
        return libelles;
    }

    @ModelAttribute
    public void addCommonAttributes(Model model, HttpServletRequest request) {
        Optional<MonitorPrincipal> principal = currentUser.principal();
        if (principal.isEmpty()) {
            return;
        }
        model.addAttribute("me", principal.get());
        model.addAttribute("accountNotice", consumeAccountNotice(request));

        // Cote de l'application ou l'on se trouve. La bascule des administrateurs
        // doit montrer ou l'on est, pas seulement ou l'on peut aller.
        model.addAttribute("adminSide", isAdminSide(request));

        // Module ouvert, lu sur l'adresse plutot que sur le compte : c'est la
        // page affichee qui fait foi, pas le dernier choix enregistre.
        AppModule courant = moduleDeLAdresse(request);
        model.addAttribute("moduleCourant", courant);
        // Null a l'accueil : aucune application n'y est ouverte, et le
        // selecteur ne doit en marquer aucune comme active.
        model.addAttribute("moduleCourantLabel", courant == null
                ? "ACCUEIL" : courant.getLabel().toUpperCase(java.util.Locale.FRENCH));
        model.addAttribute("comptaSide", courant == AppModule.COMPTABILITE);

        // Ou revenir apres avoir change de club : la ou l'on etait. Calcule ici
        // plutot qu'en trois conditions imbriquees dans le gabarit — un
        // ternaire de trop y a deja coute une erreur 500.
        model.addAttribute("retourCourant", isAdminSide(request) ? "/admin"
                : courant == null ? "/" : courant.getHome());

        // Le bouton d'administration, decide ici de bout en bout.
        remplirBoutonAdmin(model, principal.get(), request);

        // « Mes moniteurs » : l'ecran des jours prestes. La question posee est
        // « repond-elle de quelqu'un ? », et non « est-elle administratrice ? » —
        // un responsable de groupe ne l'est pas, et c'est lui le premier
        // concerne.
        model.addAttribute("peutVoirPrestations", prestations.peutQuelqueChose());

        // Accuse d'envoi d'e-mail : consomme sur les GET uniquement, pour la
        // meme raison que le message de changement de droits — un POST se
        // termine par une redirection, sans rien afficher.
        if ("GET".equalsIgnoreCase(request.getMethod())) {
            mailReceipts.consume().ifPresent(receipt -> model.addAttribute("mailReceipt", receipt));
        }

        Optional<Monitor> monitor = currentUser.monitor();
        if (monitor.isEmpty()) {
            return;
        }
        List<Alert> popups = alertService.pendingPopups(monitor.get());
        model.addAttribute("popupAlerts", popups);

        // La pop-up s'ouvre maintenant a toute l'equipe du groupe, et pas au
        // seul responsable. Or « Completer la fiche » n'est pas ouvert a tous :
        // proposer un bouton qui repondra « acces refuse » serait pire que de
        // ne pas le proposer.
        boolean peutCompleter = false;
        if (!popups.isEmpty() && popups.get(0).getStudent() != null
                && popups.get(0).getStudent().getGroup() != null) {
            peutCompleter = guard.canEditStudentRecord(popups.get(0).getStudent().getGroup().getId());
        }
        model.addAttribute("popupPeutCompleter", peutCompleter);
        // La cloche annonce tout ce qui concerne le moniteur : les alertes de son
        // groupe et les changements survenus sur son compte.
        model.addAttribute("unreadAlerts",
                alertService.unreadCount(monitor.get()) + journal.unseenCount(monitor.get()));
    }

    /**
     * Le bouton d'administration : visible ou non, ou il mene, ce qu'il annonce.
     *
     * <p>Il etait masque dans la comptabilite, et le restait dans tout module
     * qui serait venu ensuite : la condition nommait les ecrans ou l'on <em>ne
     * voulait pas</em> du bouton, liste qui s'allonge a chaque extension et que
     * personne ne pense a completer. Elle nomme desormais la seule chose qui
     * compte — etre administrateur du club en cours, ce que
     * {@code /admin/**} exige de toute facon.</p>
     *
     * <p>Le retour, lui, ramene au module ouvert sur le compte, et non
     * systematiquement aux presences : quitter l'administration depuis la
     * comptabilite doit rendre la comptabilite. Le module inconnu — un compte
     * qui n'a jamais touche a la bascule — vaut les presences.</p>
     */
    private void remplirBoutonAdmin(Model model, MonitorPrincipal me, HttpServletRequest request) {
        boolean visible = me.isAdmin();
        String lien = "/admin";
        String libelle = "Administration";

        if (isAdminSide(request)) {
            AppModule retour = me.getActiveModule();
            boolean versPresences = retour == null || retour == AppModule.PRESENCES;
            lien = versPresences ? AppModule.PRESENCES.getHome() : retour.getHome();
            libelle = versPresences ? "Vue moniteur" : retour.getLabel();
            // Un administrateur sans groupe n'a pas de vue moniteur : lui
            // proposer d'y retourner l'enverrait sur un ecran vide. Les autres
            // modules, eux, ont toujours quelque chose a montrer.
            visible = visible && (!versPresences || me.getGroupId() != null);
        }

        model.addAttribute("adminVisible", visible);
        model.addAttribute("adminLien", lien);
        model.addAttribute("adminLibelle", libelle);
    }

    /** Vrai sur les ecrans d'administration, faux sur les ecrans moniteur. */
    public static boolean isAdminSide(HttpServletRequest request) {
        String path = request.getServletPath();
        return path != null && path.startsWith("/admin");
    }

    /** Vrai sur les ecrans de comptabilite. */
    public static boolean isComptaSide(HttpServletRequest request) {
        String path = request.getServletPath();
        return path != null && path.startsWith("/compta");
    }

    /**
     * Le module auquel appartient l'adresse affichee, ou null a l'accueil.
     *
     * <p>Deduit du chemin d'accueil declare par chaque module, et non d'une
     * liste de {@code if} : ajouter un module se fait dans {@link AppModule} et
     * nulle part ailleurs. Une enumeration ecrite ici serait condamnee a oublier
     * le suivant — c'est exactement ce qui est arrive au bouton
     * d'administration, invisible depuis la comptabilite pendant deux
     * livraisons.</p>
     *
     * <p>La racine rend <strong>null</strong> : c'est l'ecran de choix, ou
     * aucune application n'est ouverte. Y repondre « presences » ferait marquer
     * une carte comme active alors qu'on n'a encore rien choisi. Toutes les
     * autres adresses inconnues appartiennent aux presences, qui sont le
     * metier de base : l'appel, les eleves, les statistiques.</p>
     */
    public static AppModule moduleDeLAdresse(HttpServletRequest request) {
        String path = request.getServletPath();
        if (path == null || "/".equals(path)) {
            return null;
        }
        for (AppModule module : AppModule.values()) {
            if (path.startsWith(module.getHome())) {
                return module;
            }
        }
        return AppModule.PRESENCES;
    }

    /**
     * Recupere le message depose par {@link AccountChangeFilter} et le retire de
     * la session pour qu'il ne s'affiche qu'une fois.
     *
     * Uniquement sur les GET : les POST se terminent par une redirection, sans
     * rien afficher. Consommer le message la ferait disparaitre sans que
     * personne ne l'ait lu.
     */
    private String consumeAccountNotice(HttpServletRequest request) {
        HttpSession session = request.getSession(false);
        if (session == null) {
            return null;
        }
        Object notice = session.getAttribute(AccountChangeFilter.NOTICE_ATTRIBUTE);
        if (notice == null) {
            return null;
        }
        if ("GET".equalsIgnoreCase(request.getMethod())) {
            session.removeAttribute(AccountChangeFilter.NOTICE_ATTRIBUTE);
            return notice.toString();
        }
        return null;
    }
}
