package com.biosynq.backend.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.HttpStatusEntryPoint;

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
            .csrf(AbstractHttpConfigurer::disable);

        return http.build();
    }

    // Il "cifratore" delle password. Lo useranno la registrazione (per salvare l'hash)
    // e il login (per confrontare la password scritta con l'hash salvato).
    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }
}
