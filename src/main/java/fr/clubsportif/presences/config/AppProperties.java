package fr.clubsportif.presences.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/** Proprietes applicatives (prefixe "app" dans application.yml). */
@Component
@ConfigurationProperties(prefix = "app")
public class AppProperties {

    /** URL publique utilisee dans les liens envoyes par e-mail. */
    private String baseUrl = "http://localhost:8080";

    private final Mail mail = new Mail();

    private final Scan scan = new Scan();

    private final BankMail bankMail = new BankMail();

    public String getBaseUrl() {
        return baseUrl;
    }

    public void setBaseUrl(String baseUrl) {
        this.baseUrl = baseUrl;
    }

    public Mail getMail() {
        return mail;
    }

    public Scan getScan() {
        return scan;
    }

    public BankMail getBankMail() {
        return bankMail;
    }

    /**
     * La boite mail ou la banque depose les extraits.
     *
     * <h2>Une boite mail est une porte ouverte</h2>
     * N'importe qui connaissant l'adresse peut y envoyer un fichier. Sans
     * filtre, un inconnu ecrirait dans la comptabilite du club. C'est pourquoi
     * {@link #senders} n'a <strong>pas</strong> de valeur par defaut : sans
     * expediteur autorise, la releve refuse de traiter quoi que ce soit et le
     * dit. Une liste vide qui laisserait tout passer serait le pire des
     * defauts — celui qui a l'air de marcher.
     */
    public static class BankMail {

        /** Faux tant que la boite n'est pas configuree. */
        private boolean enabled = false;

        private String host = "";

        private int port = 993;

        private String user = "";

        private String password = "";

        /** Le dossier a relever. La racine dans la quasi-totalite des cas. */
        private String folder = "INBOX";

        /**
         * Les expediteurs autorises, separes par des virgules. Une entree vaut
         * pour une adresse exacte ou pour un domaine entier (« @codabox.com »).
         */
        private String senders = "";

        public boolean isEnabled() {
            return enabled && !host.isBlank() && !user.isBlank() && !password.isBlank();
        }

        /** Configuree mais sans expediteur autorise : etat volontairement inerte. */
        public boolean isSansExpediteur() {
            return isEnabled() && senders.isBlank();
        }

        public java.util.List<String> expediteursAutorises() {
            java.util.List<String> liste = new java.util.ArrayList<>();
            for (String entree : senders.split(",")) {
                String propre = entree.trim().toLowerCase(java.util.Locale.ROOT);
                if (!propre.isEmpty()) {
                    liste.add(propre);
                }
            }
            return liste;
        }

        public void setEnabled(boolean enabled) {
            this.enabled = enabled;
        }

        public String getHost() {
            return host;
        }

        public void setHost(String host) {
            this.host = host;
        }

        public int getPort() {
            return port;
        }

        public void setPort(int port) {
            this.port = port;
        }

        public String getUser() {
            return user;
        }

        public void setUser(String user) {
            this.user = user;
        }

        public String getPassword() {
            return password;
        }

        public void setPassword(String password) {
            this.password = password;
        }

        public String getFolder() {
            return folder;
        }

        public void setFolder(String folder) {
            this.folder = folder;
        }

        public String getSenders() {
            return senders;
        }

        public void setSenders(String senders) {
            this.senders = senders;
        }
    }

    /**
     * Lecture automatique d'une piece justificative par l'API Claude.
     *
     * <h2>Elle est facultative, et le reste</h2>
     * Sans cle, la fonction n'existe pas : le bouton disparait de l'ecran et la
     * route repond que la lecture n'est pas configuree. La saisie manuelle,
     * elle, ne depend de rien — une comptabilite ne doit pas s'arreter parce
     * qu'un service tiers est indisponible.
     */
    public static class Scan {

        /**
         * Cle d'API Anthropic. Vide par defaut, et posee en variable
         * d'environnement : elle n'a rien a faire dans le depot.
         */
        private String apiKey = "";

        /**
         * Modele appele. Configurable parce que les identifiants de modeles
         * changent plus vite que cette application : le jour ou celui-ci
         * disparait, une variable d'environnement suffit a en designer un
         * autre, sans recompiler.
         *
         * <p>Par defaut le plus rapide et le moins cher qui lise une image :
         * une facture n'a pas besoin d'un modele de raisonnement.</p>
         */
        private String model = "claude-haiku-4-5-20251001";

        /** Secondes avant d'abandonner l'appel. La personne attend devant l'ecran. */
        private int timeoutSeconds = 60;

        public boolean isEnabled() {
            return apiKey != null && !apiKey.isBlank();
        }

        public String getApiKey() {
            return apiKey;
        }

        public void setApiKey(String apiKey) {
            this.apiKey = apiKey;
        }

        public String getModel() {
            return model;
        }

        public void setModel(String model) {
            this.model = model;
        }

        public int getTimeoutSeconds() {
            return timeoutSeconds;
        }

        public void setTimeoutSeconds(int timeoutSeconds) {
            this.timeoutSeconds = timeoutSeconds;
        }
    }

    public static class Mail {

        /** Faux quand aucun fournisseur SMTP n'est configure : les mails partent dans les logs. */
        private boolean enabled = false;

        private String from = "presences@exemple.fr";

        private String fromName = "Presences";

        /**
         * Cle d'API Brevo (v3). Quand elle est renseignee, les e-mails partent par
         * l'API HTTPS de Brevo plutot que par SMTP : c'est la seule voie qui
         * fonctionne chez un hebergeur qui bloque les ports SMTP sortants.
         */
        private String apiKey = "";

        public boolean isEnabled() {
            return enabled;
        }

        public void setEnabled(boolean enabled) {
            this.enabled = enabled;
        }

        public String getFrom() {
            return from;
        }

        public void setFrom(String from) {
            this.from = from;
        }

        public String getFromName() {
            return fromName;
        }

        public void setFromName(String fromName) {
            this.fromName = fromName;
        }

        public String getApiKey() {
            return apiKey;
        }

        public void setApiKey(String apiKey) {
            this.apiKey = apiKey;
        }
    }
}
