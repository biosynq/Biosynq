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

// Le regole di sicurezza del backend, cioè chi può chiamare quali indirizzi.
// Appena si aggiunge Spring Security al pom.xml è tutto chiuso, e qui diciamo cosa aprire.
// Configuration dice a Spring che in questa classe ci sono delle impostazioni,
// e ogni metodo con @Bean crea un oggetto che Spring si tiene e passa a chi lo chiede
@Configuration
public class SicurezzaConfig {

    // le regole, Spring le controlla su ogni richiesta prima che arrivi al controller.
    // si leggono dall'alto in basso e vale la prima che corrisponde
    @Bean
    public SecurityFilterChain regole(HttpSecurity http) throws Exception {
        http
            .authorizeHttpRequests(indirizzi -> indirizzi
                // questi sono aperti a tutti senza login.
                // la stazione ESP32 non fa login, si fa riconoscere con mac e token (lo controlla StazioneService)
                .requestMatchers(HttpMethod.POST, "/api/v1/station").permitAll()
                // per registrarsi e fare login ovviamente non si è ancora entrati
                .requestMatchers(HttpMethod.POST, "/api/v1/auth/registrazione", "/api/v1/auth/login").permitAll()
                // la conferma dell'email: chi apre il link (o chiede di rimandarlo) non può ancora essere entrato
                .requestMatchers(HttpMethod.POST, "/api/v1/auth/conferma", "/api/v1/auth/rimanda-conferma").permitAll()
                // la password dimenticata: chi la usa per forza non riesce a fare login
                .requestMatchers(HttpMethod.POST, "/api/v1/auth/password-dimenticata", "/api/v1/auth/nuova-password").permitAll()
                // la "sveglia" di cron-job.org per Render (PingController)
                .requestMatchers(HttpMethod.GET, "/api/ping").permitAll()
                // l'elenco delle colture, sono uguali per tutti e non c'è niente di privato
                .requestMatchers(HttpMethod.GET, "/api/v1/colture").permitAll()
                // tutto il resto sotto /api/ solo dopo il login (** vuol dire "qualsiasi cosa dopo")
                .requestMatchers("/api/**").authenticated()
                // il resto (le pagine del sito React, se un giorno le servisse Spring Boot) è pubblico
                .anyRequest().permitAll()
            )
            // se qualcuno chiama un indirizzo chiuso senza login rispondiamo 401 (non autenticato),
            // invece della pagina di login in HTML che Spring farebbe vedere di suo, tanto noi usiamo React
            .exceptionHandling(errori -> errori
                .authenticationEntryPoint(new HttpStatusEntryPoint(HttpStatus.UNAUTHORIZED))
            )
            // il CSRF lo spegniamo. È una protezione contro i siti esterni che provano a usare il cookie
            // dell'utente, ma noi la otteniamo già col cookie SameSite=Lax (in application.properties):
            // il browser non manda il cookie nelle richieste POST che partono da altri siti
            .csrf(AbstractHttpConfigurer::disable)
            // di suo Spring, quando risponde 401, crea una sessione per ricordarsi "dove volevi andare"
            // e riportarti lì dopo il login (serve ai siti con pagine HTML). A noi non serve perché ci pensa React,
            // e sprecherebbe memoria con una sessione per ogni visitatore che non ha fatto login
            .requestCache(AbstractHttpConfigurer::disable)
            // il logout (POST /api/v1/auth/logout) lo fa Spring da solo, non serve un metodo nel controller:
            // cancella la sessione sul server e il cookie nel browser, poi risponde 200
            .logout(logout -> logout
                .logoutUrl("/api/v1/auth/logout")
                .deleteCookies("JSESSIONID")
                .logoutSuccessHandler(new HttpStatusReturningLogoutSuccessHandler(HttpStatus.OK))
            );

        return http.build();
    }

    // Il "controllore" del login: riceve email e password e dice se sono giuste.
    // Si fa aiutare da due cose: UserDetailsService (che è il nostro UtenteService) cerca l'utente
    // per email nel database, e PasswordEncoder (BCrypt, qui sotto) confronta la password scritta
    // col password_hash salvato
    @Bean
    public AuthenticationManager authenticationManager(UserDetailsService cercaUtenti, PasswordEncoder passwordEncoder) {
        DaoAuthenticationProvider controllore = new DaoAuthenticationProvider(cercaUtenti);
        controllore.setPasswordEncoder(passwordEncoder);
        return new ProviderManager(controllore);
    }

    // BCrypt, quello che trasforma le password in hash. Lo usano la registrazione (per salvare l'hash)
    // e il login (per confrontare la password scritta con l'hash salvato)
    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }
}
