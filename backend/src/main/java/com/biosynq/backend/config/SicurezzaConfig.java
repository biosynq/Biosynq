package com.biosynq.backend.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.ProviderManager;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.HttpStatusEntryPoint;
import org.springframework.security.web.authentication.logout.HttpStatusReturningLogoutSuccessHandler;

// Le regole di sicurezza del backend: chi può chiamare quali indirizzi.
// Appena si aggiunge Spring Security al pom.xml, TUTTO è chiuso: qui diciamo cosa aprire.
@Configuration
public class SicurezzaConfig {

    // Le regole, controllate da Spring su OGNI richiesta prima che arrivi al controller.
    @Bean
    public SecurityFilterChain regole(HttpSecurity http) throws Exception {
        http
            .authorizeHttpRequests(indirizzi -> indirizzi
                // Aperti a tutti, senza login:
                // - la stazione ESP32 non fa login: si riconosce con mac + token (lo controlla StazioneService)
                .requestMatchers(HttpMethod.POST, "/api/v1/station").permitAll()
                // - per registrarsi e fare login ovviamente non si può essere già loggati
                .requestMatchers(HttpMethod.POST, "/api/v1/auth/registrazione", "/api/v1/auth/login").permitAll()
                // - conferma dell'email: chi apre il link (o chiede di rimandarlo) non può essere ancora loggato
                .requestMatchers(HttpMethod.POST, "/api/v1/auth/conferma", "/api/v1/auth/rimanda-conferma").permitAll()
                // - password dimenticata: per definizione chi la usa non riesce a fare login
                .requestMatchers(HttpMethod.POST, "/api/v1/auth/password-dimenticata", "/api/v1/auth/nuova-password").permitAll()
                // - la "sveglia" di cron-job.org per Render
                .requestMatchers(HttpMethod.GET, "/api/ping").permitAll()
                // - l'elenco delle colture: dati uguali per tutti, niente di riservato
                .requestMatchers(HttpMethod.GET, "/api/v1/colture").permitAll()
                // Tutti gli altri dati (/api/...) solo dopo il login
                .requestMatchers("/api/**").authenticated()
                // Il resto (le pagine del sito React, quando Spring Boot le servirà su Render) è pubblico
                .anyRequest().permitAll()
            )
            // Se qualcuno chiama un indirizzo chiuso senza login, si risponde 401 "non autenticato"
            // (invece della pagina di login HTML che Spring mostrerebbe di suo: noi usiamo React).
            .exceptionHandling(errori -> errori
                .authenticationEntryPoint(new HttpStatusEntryPoint(HttpStatus.UNAUTHORIZED))
            )
            // CSRF spento: è una protezione contro siti esterni che provano a usare il cookie
            // dell'utente. La otteniamo con il cookie "SameSite=Lax" (application.properties):
            // il browser non manda il cookie nelle richieste POST che partono da altri siti.
            .csrf(AbstractHttpConfigurer::disable)
            // Spring di suo, davanti a un 401, crea una sessione per ricordare "dove volevi andare"
            // e riportarti lì dopo il login (utile per siti con pagine HTML). A noi non serve
            // (ci pensa React) e sprecherebbe memoria con una sessione per ogni visitatore non loggato.
            .requestCache(AbstractHttpConfigurer::disable)
            // Logout: POST /api/v1/auth/logout lo gestisce Spring da solo (non serve un metodo nel controller):
            // cancella la sessione sul server e il cookie nel browser, poi risponde 200.
            .logout(logout -> logout
                .logoutUrl("/api/v1/auth/logout")
                .deleteCookies("JSESSIONID")
                .logoutSuccessHandler(new HttpStatusReturningLogoutSuccessHandler(HttpStatus.OK))
            );

        return http.build();
    }

    // Il "controllore" del login: riceve email + password e dice se sono giuste.
    // Lavora con due aiutanti:
    // - UserDetailsService (il nostro UtenteService): cerca l'utente per email nel database;
    // - PasswordEncoder (BCrypt, sotto): confronta la password scritta con il password_hash salvato.
    @Bean
    public AuthenticationManager authenticationManager(UserDetailsService cercaUtenti, PasswordEncoder passwordEncoder) {
        DaoAuthenticationProvider controllore = new DaoAuthenticationProvider(cercaUtenti);
        controllore.setPasswordEncoder(passwordEncoder);
        return new ProviderManager(controllore);
    }

    // Il "cifratore" delle password. Lo useranno la registrazione (per salvare l'hash)
    // e il login (per confrontare la password scritta con l'hash salvato).
    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }
}
