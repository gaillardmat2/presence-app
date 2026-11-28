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
            groupe.add(new Lien("Faire l'appel", "Qui est là aujourd'hui ?", "/appel", "#9BCB1F", Icones.COCHE));
            groupe.add(new Lien("Mes élèves", "Fiches, contacts, ceintures", "/eleves", "#2F6BFF", Icones.PERSONNES));
            groupe.add(new Lien("Ma présence", "Je viens ou pas ?", "/ma-presence", "#E8620C", Icones.CALENDRIER));
            groupe.add(new Lien("Registre du groupe", "Qui était là, séance par séance", "/registre",
                    "#7C3AED", Icones.REGISTRE));
            groupe.add(new Lien("Statistiques", "Taux de présence", "/statistiques", "#0E8A68", Icones.GRAPHIQUE));
        }
        if (peutVoirPrestations) {
            groupe.add(new Lien("Jours prestés de l'équipe", "Le temps presté par les moniteurs",
                    "/mes-moniteurs", "#4B5263", Icones.HORLOGE));
        }
        ajouter(rubriques, "Mon groupe", groupe);

        // --- Le club : ce qui concerne tout le monde.
        List<Lien> club = new ArrayList<>();
        club.add(new Lien("Stages", "Stages et événements", "/stages", "#D6246E", Icones.ETOILE));
        if (me.getModules().contains(AppModule.COURS)) {
            club.add(new Lien("Cours", "Techniques et séances", "/cours", "#0B7FA3", Icones.LIVRE));
        }
        if (me.getModules().contains(AppModule.SONDAGES)) {
            club.add(new Lien("Sondages", "Questionnaires", "/sondages", "#A86A00", Icones.BULLE));
        }
        if (me.isBoardMember() || sysadmin) {
            club.add(new Lien("Conseil d'administration", "Documents du conseil", "/ca", "#12151C", Icones.DOSSIER));
        }
        ajouter(rubriques, "Le club", club);

        // --- L'administration, rangee en quatre familles plutot qu'en une
        // ligne de quinze onglets. Les responsables y voient tout ce qu'ils
        // peuvent faire, d'un coup d'oeil.
        if (admin) {
            ajouter(rubriques, "Gérer les personnes", List.of(
                    new Lien("Moniteurs", "Comptes, groupes, rôles", "/admin/moniteurs", "#2F6BFF", Icones.PERSONNES),
                    new Lien("Tous les élèves", "Les élèves de tout le club", "/admin/eleves", "#2F6BFF",
                            Icones.PERSONNES),
                    new Lien("Membres", "Tout le monde, et la cotisation", "/admin/membres", "#2F6BFF",
                            Icones.PERSONNES),
                    new Lien("Administrateurs", "Qui gère le club", "/admin/administrateurs", "#2F6BFF",
                            Icones.CLE)));

            ajouter(rubriques, "Gérer le club", List.of(
                    new Lien("Tableau de bord", "L'état du club en un coup d'œil", "/admin", "#7C3AED",
                            Icones.TABLEAU),
                    new Lien("Clubs", "Nom, adresse, jours de cours", "/admin/clubs", "#7C3AED", Icones.MAISON),
                    new Lien("Groupes", "Les groupes et leurs horaires", "/admin/groupes", "#7C3AED",
                            Icones.GROUPES),
                    new Lien("Gérer les stages", "Créer, fixer le prix", "/admin/stages", "#7C3AED", Icones.ETOILE),
                    new Lien("Laissez-passer", "Demandes des ceintures noires", "/admin/laissez-passer",
                            "#7C3AED", Icones.CLE),
                    new Lien("Registre du club", "Les présences de tous les groupes", "/admin/registre",
                            "#7C3AED", Icones.REGISTRE)));
        }

        List<Lien> argent = new ArrayList<>();
        if (me.getModules().contains(AppModule.COMPTABILITE)) {
            argent.add(new Lien("Comptabilité", "Livre, banque, comptes", "/compta", "#0E8A68", Icones.EURO));
        }
        if (admin) {
            argent.add(new Lien("Cotisations", "Qui a payé", "/admin/cotisations", "#0E8A68", Icones.EURO));
            argent.add(new Lien("Prestations", "Paie des moniteurs, en Excel", "/admin/prestations", "#0E8A68",
                    Icones.HORLOGE));
        }
        if (sysadmin) {
            argent.add(new Lien("Plan comptable", "Les rubriques du livre", "/admin/plan-comptable", "#0E8A68",
                    Icones.REGISTRE));
        }
        ajouter(rubriques, "Argent", argent);

        if (admin) {
            List<Lien> suivi = new ArrayList<>();
            suivi.add(new Lien("Qui reçoit les alertes", "Destinataires des absences", "/admin/destinataires",
                    "#E8620C", Icones.CLOCHE));
            if (sysadmin) {
                suivi.add(new Lien("Système et sauvegardes", "Sauvegardes, journal, réglages", "/admin/systeme",
                        "#E8620C", Icones.ENGRENAGE));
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
