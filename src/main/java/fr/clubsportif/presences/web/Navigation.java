package fr.clubsportif.presences.web;

import fr.clubsportif.presences.domain.AppModule;
import fr.clubsportif.presences.security.MonitorPrincipal;

import java.util.ArrayList;
import java.util.List;

/**
 * Le menu de l'application : LA liste de tout ce qu'on peut ouvrir.
 *
 * <h2>Une seule source</h2>
 * Le menu est construit ici, une fois, pour la personne connectee. Le gabarit
 * {@code fragments/menu.html} l'affiche ensuite de deux facons :
 * <ul>
 *   <li>sur grand ecran (Fold ouvert, ordinateur), en colonne a gauche, toujours visible ;</li>
 *   <li>sur telephone, dans un panneau qui s'ouvre par le bouton « Menu » de la
 *       barre du bas, et qui couvre tout l'ecran.</li>
 * </ul>
 * L'accueil du telephone montre les memes liens en tuiles. Les trois ne sont
 * jamais visibles en meme temps : une destination n'apparait donc qu'une fois
 * a l'ecran.
 *
 * <h2>Qui voit quoi</h2>
 * Chaque lien n'apparait qu'a ceux qui ont le droit de l'ouvrir — les memes
 * conditions qu'avant la refonte. Un lien qui menerait a « Acces refuse » ne
 * doit jamais s'afficher.
 *
 * <h2>Ajouter une page au menu</h2>
 * Une ligne dans {@link #pour}, dans la bonne rubrique, avec sa condition.
 * Rien d'autre : ni le gabarit ni le CSS ne changent.
 */
public final class Navigation {

    private Navigation() {
    }

    /**
     * Un lien du menu.
     *
     * @param libelle     le nom affiche : court, en mots de tous les jours
     * @param description une phrase pour la tuile de l'accueil
     * @param url         l'adresse, inchangee depuis avant la refonte
     * @param couleur     la couleur de la pastille et de la tuile
     * @param icone       le dessin, en SVG (constante de {@link Icones})
     */
    public record Lien(String libelle, String description, String url, String couleur, String icone) {
    }

    /** Une rubrique du menu : un titre et ses liens. */
    public record Rubrique(String titre, List<Lien> liens) {
    }

    /**
     * Le menu complet, pour une page donnee.
     *
     * @param rubriques les rubriques, dans l'ordre d'affichage
     * @param urlActive l'adresse du lien de la page ouverte, ou null
     * @param chemin    l'adresse de la page ouverte
     */
    public record Menu(List<Rubrique> rubriques, String urlActive, String chemin) {

        /** Vrai pour le lien de la page affichee : il est surligne. */
        public boolean estActif(Lien lien) {
            return lien.url().equals(urlActive);
        }

        /** Vrai si la page affichee est cette adresse, ou une page en dessous. */
        public boolean estSur(String url) {
            return chemin != null && (chemin.equals(url) || chemin.startsWith(url + "/"));
        }

        /**
         * La rubrique de la page ouverte, ou null. Sur telephone, ses liens
         * s'affichent en haut de la page : on passe de « Moniteurs » a
         * « Membres » sans rouvrir le menu.
         */
        public Rubrique rubriqueActive() {
            for (Rubrique rubrique : rubriques) {
                for (Lien lien : rubrique.liens()) {
                    if (estActif(lien)) {
                        return rubrique;
                    }
                }
            }
            return null;
        }
    }

    /**
     * Construit le menu de cette personne.
     *
     * @param me                  la personne connectee
     * @param chemin              l'adresse de la page affichee, pour surligner son lien
     * @param peutVoirPrestations vrai si elle repond des jours prestes d'une equipe
     */
    public static Menu pour(MonitorPrincipal me, String chemin, boolean peutVoirPrestations) {
        List<Rubrique> rubriques = new ArrayList<>();
        boolean admin = me.isAdmin();
        boolean sysadmin = me.isSysadmin();

        // --- Mon groupe : ce qu'on fait chaque semaine.
        List<Lien> groupe = new ArrayList<>();
        if (me.getGroupId() != null && me.getModules().contains(AppModule.PRESENCES)) {
            groupe.add(new Lien("Faire l'appel", "Qui est là aujourd'hui ?", "/appel", Couleurs.VERT, Icones.COCHE));
            groupe.add(new Lien("Mes élèves", "Fiches, contacts, ceintures", "/eleves", Couleurs.BLEU, Icones.PERSONNES));
            groupe.add(new Lien("Ma présence", "Je viens ou pas ?", "/ma-presence", Couleurs.ORANGE, Icones.CALENDRIER));
            groupe.add(new Lien("Registre du groupe", "Qui était là, séance par séance", "/registre",
                    Couleurs.VIOLET, Icones.REGISTRE));
            groupe.add(new Lien("Statistiques", "Taux de présence", "/statistiques", Couleurs.SARCELLE, Icones.GRAPHIQUE));
        }
        if (peutVoirPrestations) {
            groupe.add(new Lien("Jours prestés de l'équipe", "Le temps presté par les moniteurs",
                    "/mes-moniteurs", Couleurs.INDIGO, Icones.HORLOGE));
        }
        ajouter(rubriques, "Mon groupe", groupe);

        // --- Le club : ce qui concerne tout le monde.
        List<Lien> club = new ArrayList<>();
        club.add(new Lien("Stages", "Stages et événements", "/stages", Couleurs.ROSE, Icones.ETOILE));
        if (me.getModules().contains(AppModule.COURS)) {
            club.add(new Lien("Cours", "Techniques et séances", "/cours", Couleurs.CYAN, Icones.LIVRE));
        }
        if (me.getModules().contains(AppModule.SONDAGES)) {
            club.add(new Lien("Sondages", "Questionnaires", "/sondages", Couleurs.AMBRE, Icones.BULLE));
        }
        if (me.isBoardMember() || sysadmin) {
            club.add(new Lien("Conseil d'administration", "Documents du conseil", "/ca", Couleurs.BRIQUE, Icones.DOSSIER));
        }
        ajouter(rubriques, "Le club", club);

        // --- L'administration, rangee en quatre familles plutot qu'en une
        // ligne de quinze onglets. Les responsables y voient tout ce qu'ils
        // peuvent faire, d'un coup d'oeil.
        if (admin) {
            ajouter(rubriques, "Gérer les personnes", List.of(
                    new Lien("Moniteurs", "Comptes, groupes, rôles", "/admin/moniteurs", Couleurs.BLEU, Icones.PERSONNES),
                    new Lien("Tous les élèves", "Les élèves de tout le club", "/admin/eleves", Couleurs.BLEU,
                            Icones.PERSONNES),
                    new Lien("Membres", "Tout le monde, et la cotisation", "/admin/membres", Couleurs.BLEU,
                            Icones.PERSONNES),
                    new Lien("Administrateurs", "Qui gère le club", "/admin/administrateurs", Couleurs.BLEU,
                            Icones.CLE)));

            ajouter(rubriques, "Gérer le club", List.of(
                    new Lien("Tableau de bord", "L'état du club en un coup d'œil", "/admin", Couleurs.VIOLET,
                            Icones.TABLEAU),
                    new Lien("Clubs", "Nom, adresse, jours de cours", "/admin/clubs", Couleurs.VIOLET, Icones.MAISON),
                    new Lien("Groupes", "Les groupes et leurs horaires", "/admin/groupes", Couleurs.VIOLET,
                            Icones.GROUPES),
                    new Lien("Gérer les stages", "Créer, fixer le prix", "/admin/stages", Couleurs.VIOLET, Icones.ETOILE),
                    new Lien("Laissez-passer", "Demandes des ceintures noires", "/admin/laissez-passer",
                            Couleurs.VIOLET, Icones.CLE),
                    new Lien("Registre du club", "Les présences de tous les groupes", "/admin/registre",
                            Couleurs.VIOLET, Icones.REGISTRE)));
        }

        List<Lien> argent = new ArrayList<>();
        if (me.getModules().contains(AppModule.COMPTABILITE)) {
            argent.add(new Lien("Comptabilité", "Livre, banque, comptes", "/compta", Couleurs.SARCELLE, Icones.EURO));
        }
        if (admin) {
            argent.add(new Lien("Cotisations", "Qui a payé", "/admin/cotisations", Couleurs.SARCELLE, Icones.EURO));
            argent.add(new Lien("Prestations", "Paie des moniteurs, en Excel", "/admin/prestations", Couleurs.SARCELLE,
                    Icones.HORLOGE));
        }
        if (sysadmin) {
            argent.add(new Lien("Plan comptable", "Les rubriques du livre", "/admin/plan-comptable", Couleurs.SARCELLE,
                    Icones.REGISTRE));
        }
        ajouter(rubriques, "Argent", argent);

        if (admin) {
            List<Lien> suivi = new ArrayList<>();
            suivi.add(new Lien("Qui reçoit les alertes", "Destinataires des absences", "/admin/destinataires",
                    Couleurs.ORANGE, Icones.CLOCHE));
            if (sysadmin) {
                suivi.add(new Lien("Système et sauvegardes", "Sauvegardes, journal, réglages", "/admin/systeme",
                        Couleurs.ORANGE, Icones.ENGRENAGE));
            }
            ajouter(rubriques, "Suivi", suivi);
        }

        return new Menu(rubriques, lienActif(rubriques, chemin), chemin);
    }

    /** N'ajoute une rubrique que si elle a au moins un lien : pas de titre seul. */
    private static void ajouter(List<Rubrique> rubriques, String titre, List<Lien> liens) {
        if (!liens.isEmpty()) {
            rubriques.add(new Rubrique(titre, List.copyOf(liens)));
        }
    }

    /**
     * Le lien de la page affichee : celui dont l'adresse est le plus long debut
     * du chemin. « /admin/moniteurs/12 » allume « Moniteurs », et non
     * « Tableau de bord » (/admin).
     */
    static String lienActif(List<Rubrique> rubriques, String chemin) {
        if (chemin == null) {
            return null;
        }
        String meilleur = null;
        for (Rubrique rubrique : rubriques) {
            for (Lien lien : rubrique.liens()) {
                String url = lien.url();
                boolean correspond = chemin.equals(url) || chemin.startsWith(url + "/");
                if (correspond && (meilleur == null || url.length() > meilleur.length())) {
                    meilleur = url;
                }
            }
        }
        return meilleur;
    }

    /**
     * Les couleurs des liens : la pastille du menu et le fond de la tuile sur
     * l'accueil. Une seule palette, pour que l'application reste coherente.
     *
     * <p>Chacune est assez franche pour porter un texte blanc, sur fond clair
     * comme en mode sombre. Les liens d'une meme rubrique d'administration
     * partagent leur couleur : on reconnait la rubrique d'un coup d'oeil.</p>
     */
    public static final class Couleurs {
        private Couleurs() {
        }

        public static final String BLEU = "#2563EB";
        public static final String VIOLET = "#7C3AED";
        public static final String ORANGE = "#EA580C";
        public static final String VERT = "#16A34A";
        public static final String SARCELLE = "#0D9488";
        public static final String CYAN = "#0891B2";
        public static final String ROSE = "#DB2777";
        public static final String AMBRE = "#D97706";
        public static final String INDIGO = "#4F46E5";
        public static final String BRIQUE = "#C2410C";
    }

    /**
     * Les dessins du menu, en SVG. Ce sont des constantes du programme, jamais
     * du texte saisi : le gabarit peut donc les inserer tels quels.
     */
    public static final class Icones {
        private Icones() {
        }

        public static final String COCHE = "<path d=\"M20 6 9 17l-5-5\"/>";
        public static final String PERSONNES = "<circle cx=\"9\" cy=\"8\" r=\"3.2\"/>"
                + "<path d=\"M3 20a6 6 0 0 1 12 0M17 8.5a2.6 2.6 0 0 1 0 5M18 20a5.5 5.5 0 0 0-1.6-3.9\"/>";
        public static final String CALENDRIER = "<rect x=\"3\" y=\"5\" width=\"18\" height=\"16\" rx=\"2\"/>"
                + "<path d=\"M8 3v4M16 3v4M3 11h18\"/>";
        public static final String REGISTRE = "<path d=\"M4 5h16v14H4zM8 9h8M8 13h5\"/>";
        public static final String GRAPHIQUE = "<path d=\"M4 20V10M10 20V4M16 20v-7M22 20H2\"/>";
        public static final String HORLOGE = "<circle cx=\"12\" cy=\"12\" r=\"9\"/><path d=\"M12 7v5l3 2\"/>";
        public static final String ETOILE = "<path d=\"m12 3 2.6 5.3 5.9.9-4.3 4.1 1 5.8L12 16.4 6.8 19.1l1-5.8"
                + "L3.5 9.2l5.9-.9Z\"/>";
        public static final String LIVRE = "<path d=\"M12 6.5C10.5 5.2 8.6 4.6 6 4.6v13c2.6 0 4.5.6 6 1.9"
                + "M12 6.5c1.5-1.3 3.4-1.9 6-1.9v13c-2.6 0-4.5.6-6 1.9M12 6.5v13\"/>";
        public static final String BULLE = "<path d=\"M4 5h16v11H8l-4 4zM8 9h8M8 12h5\"/>";
        public static final String DOSSIER = "<path d=\"M4 5.5A1.5 1.5 0 0 1 5.5 4H10l2 2.5h6.5A1.5 1.5 0 0 1 20 8"
                + "v10a1.5 1.5 0 0 1-1.5 1.5h-13A1.5 1.5 0 0 1 4 18ZM8 13h8M8 16.5h5\"/>";
        public static final String CLE = "<circle cx=\"8\" cy=\"15\" r=\"4\"/><path d=\"m11 12 9-9M17 6l3 3\"/>";
        public static final String TABLEAU = "<rect x=\"3\" y=\"3\" width=\"7\" height=\"9\" rx=\"1.5\"/>"
                + "<rect x=\"14\" y=\"3\" width=\"7\" height=\"5\" rx=\"1.5\"/>"
                + "<rect x=\"14\" y=\"12\" width=\"7\" height=\"9\" rx=\"1.5\"/>"
                + "<rect x=\"3\" y=\"16\" width=\"7\" height=\"5\" rx=\"1.5\"/>";
        public static final String MAISON = "<path d=\"M3 11 12 4l9 7v9H3zM9 20v-6h6v6\"/>";
        public static final String GROUPES = "<circle cx=\"7\" cy=\"8\" r=\"3\"/><circle cx=\"17\" cy=\"8\" r=\"3\"/>"
                + "<path d=\"M2 20a5 5 0 0 1 10 0M12 20a5 5 0 0 1 10 0\"/>";
        public static final String EURO = "<path d=\"M17 6.5A7 7 0 1 0 17 17.5M4 10h9M4 14h9\"/>";
        public static final String CLOCHE = "<path d=\"M18 8a6 6 0 1 0-12 0c0 6-3 7-3 7h18s-3-1-3-7M10.5 21a2 2 0 0 0 3 0\"/>";
        public static final String ENGRENAGE = "<circle cx=\"12\" cy=\"12\" r=\"3\"/><path d=\"M12 2v3M12 19v3M4.9 4.9"
                + "l2.1 2.1M17 17l2.1 2.1M2 12h3M19 12h3M4.9 19.1 7 17M17 7l2.1-2.1\"/>";
    }
}
