package fr.clubsportif.presences.config;

import fr.clubsportif.presences.security.AccountChangeFilter;
import fr.clubsportif.presences.security.MonitorUserDetailsService;
import fr.clubsportif.presences.service.AccountJournal;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.intercept.AuthorizationFilter;

@Configuration
@EnableWebSecurity
public class SecurityConfig {

    private final MonitorUserDetailsService userDetailsService;

    public SecurityConfig(MonitorUserDetailsService userDetailsService) {
        this.userDetailsService = userDetailsService;
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    public DaoAuthenticationProvider authenticationProvider(PasswordEncoder passwordEncoder) {
        DaoAuthenticationProvider provider = new DaoAuthenticationProvider();
        provider.setUserDetailsService(userDetailsService);
        provider.setPasswordEncoder(passwordEncoder);
        provider.setHideUserNotFoundExceptions(true);
        return provider;
    }

    @Bean
    public SecurityFilterChain filterChain(HttpSecurity http,
                                           DaoAuthenticationProvider authenticationProvider,
                                           AccountJournal journal)
            throws Exception {

        http
                .authenticationProvider(authenticationProvider)
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(
                                "/login",
                                "/mot-de-passe-oublie",
                                "/reinitialisation/**",
                                "/inscription/**",
                                "/css/**",
                                "/js/**",
                                "/img/**",
                                "/icons/**",
                                "/manifest.webmanifest",
                                "/sw.js",
                                "/hors-ligne",
                                "/favicon.ico",
                                "/error",
                                // Le point d'appel du reveil automatique. Il ne
                                // rend qu'un mot et une duree, sans toucher a la
                                // base ; exiger un compte reviendrait a demander
                                // au workflow de se connecter pour dire bonjour.
                                "/sante",
                                // Le formulaire de sondage a lien public. Le
                                // jeton EST l'autorisation : long, tire au
                                // hasard, et porte par l'adresse. Exiger un
                                // compte ici reviendrait a ne plus pouvoir
                                // interroger les parents, qui n'en ont pas.
                                "/s/**"
                        ).permitAll()
                        // Le depot du conseil d'administration. Le role de
                        // gerant n'ouvre rien ici : diriger le logiciel n'est
                        // pas sieger au conseil. Le club concerne est verifie
                        // dans le service, une URL ne sachant pas de quel club
                        // on parle.
                        .requestMatchers("/ca/**").hasAnyRole("BOARD", "SYSADMIN")
                        .requestMatchers("/admin/systeme/**").hasRole("SYSADMIN")
                        .requestMatchers("/admin/**").hasAnyRole("CLUB_ADMIN", "SYSADMIN")
                        // La comptabilite est affaire de gestion, pas
                        // d'encadrement : elle suit les memes roles que
                        // l'administration. Le club concerne, lui, se verifie
                        // dans le controleur — une URL ne sait pas de quel club
                        // on parle.
                        .requestMatchers("/compta/**").hasAnyRole("CLUB_ADMIN", "SYSADMIN")
                        // Les sondages sont ouverts a toute personne
                        // connectee : chacun ecrit et depouille les siens. Ce
                        // qui les separe n'est pas une regle d'URL mais le
                        // createur de chaque sondage, verifie dans
                        // SurveyService — une regle d'URL ne saurait pas dire
                        // « celui-ci est a vous et celui-la non ».
                        .anyRequest().authenticated()
                )
                .formLogin(form -> form
                        .loginPage("/login")
                        .loginProcessingUrl("/login")
                        .usernameParameter("email")
                        .passwordParameter("password")
                        .defaultSuccessUrl("/", true)
                        .failureUrl("/login?erreur")
                        .permitAll()
                )
                .rememberMe(remember -> remember
                        .key("presences-club-sportif")
                        .tokenValiditySeconds(60 * 60 * 24 * 30)
                        .userDetailsService(userDetailsService)
                )
                .logout(logout -> logout
                        .logoutUrl("/deconnexion")
                        .logoutSuccessUrl("/login?deconnecte")
                        .permitAll()
                )
                .exceptionHandling(ex -> ex.accessDeniedPage("/acces-refuse"))

                // Avant l'autorisation : les regles d'URL doivent voir le role reel,
                // pas celui fige a la connexion.
                .addFilterBefore(new AccountChangeFilter(userDetailsService, journal), AuthorizationFilter.class);

        return http.build();
    }
}
