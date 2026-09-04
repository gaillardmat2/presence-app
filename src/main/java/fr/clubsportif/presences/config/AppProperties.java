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

    public String getBaseUrl() {
        return baseUrl;
    }

    public void setBaseUrl(String baseUrl) {
        this.baseUrl = baseUrl;
    }

    public Mail getMail() {
        return mail;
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
