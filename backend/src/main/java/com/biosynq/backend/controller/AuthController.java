package com.biosynq.backend.controller;

import com.biosynq.backend.dto.LoginDto;
import com.biosynq.backend.dto.ProfiloDto;
import com.biosynq.backend.dto.RegistrazioneDto;
import com.biosynq.backend.service.UtenteService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.security.Principal;

// Indirizzi dell'autenticazione: registrazione, login, "chi sono io".
// Il logout (POST /api/v1/auth/logout) non è qui: lo fa Spring da solo (vedi SicurezzaConfig).
@RestController
public class AuthController {

    private final UtenteService utenteService;

    // Il "controllore" del login creato con @Bean in SicurezzaConfig.
    private final AuthenticationManager authenticationManager;

    // Dove si salva "chi è loggato": nella sessione (la scheda sul server collegata al cookie).
    private final SecurityContextRepository archivioSessioni = new HttpSessionSecurityContextRepository();

    public AuthController(UtenteService utenteService, AuthenticationManager authenticationManager) {
        this.utenteService = utenteService;
        this.authenticationManager = authenticationManager;
    }

    // POST /api/v1/auth/registrazione  (aperto a tutti: vedi SicurezzaConfig)
    // @Valid = prima di entrare controlla le annotazioni di RegistrazioneDto (@NotBlank, @Email...).
    // @ResponseStatus(CREATED) = se va tutto bene risponde 201 "creato" invece del solito 200.
    @PostMapping("/api/v1/auth/registrazione")
    @ResponseStatus(HttpStatus.CREATED)
    public ProfiloDto registrazione(@Valid @RequestBody RegistrazioneDto dati) {
        return utenteService.registra(dati);
    }

    // POST /api/v1/auth/login  (aperto a tutti)
    // Se email e password sono giuste crea la sessione: il browser riceve il cookie JSESSIONID
    // e lo rimanderà da solo a ogni richiesta. Risponde con il profilo (come la registrazione).
    // Sta nel controller e non nel service perché lavora con la richiesta e la risposta HTTP (il cookie).
    // HttpServletRequest / HttpServletResponse = la richiesta e la risposta "grezze": Spring ce le passa se le chiediamo.
    @PostMapping("/api/v1/auth/login")
    public ProfiloDto login(@Valid @RequestBody LoginDto dati,
                            HttpServletRequest request, HttpServletResponse response) {

        // 1) Email e password sono giuste? Il controllore cerca l'utente (loadUserByUsername)
        //    e confronta la password con BCrypt. Se qualcosa non va lancia un'AuthenticationException.
        Authentication autenticazione;
        try {
            autenticazione = authenticationManager.authenticate(
                    UsernamePasswordAuthenticationToken.unauthenticated(dati.email(), dati.password()));
        } catch (AuthenticationException e) {
            // Stesso messaggio se manca l'email o se è sbagliata la password:
            // così chi prova a indovinare non scopre quali email sono registrate.
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "email o password errati");
        }

        // 2) Se il browser aveva già una sessione (es. da un login precedente) la buttiamo
        //    e ne creiamo una nuova: un numero di sessione "vecchio", magari copiato da altri,
        //    non deve diventare valido dopo il login.
        HttpSession vecchia = request.getSession(false);   // false = "dammi quella che c'è, non crearne una"
        if (vecchia != null) {
            vecchia.invalidate();
        }

        // 3) Scriviamo "è loggato l'utente X" e lo salviamo nella sessione:
        //    è questo che fa nascere il cookie JSESSIONID nella risposta.
        SecurityContext contesto = SecurityContextHolder.createEmptyContext();
        contesto.setAuthentication(autenticazione);
        SecurityContextHolder.setContext(contesto);
        archivioSessioni.saveContext(contesto, request, response);

        // getName() = lo "username" dell'utente, cioè la sua email.
        return utenteService.profilo(autenticazione.getName());
    }

    // GET /api/v1/auth/me  (serve il login: sta sotto /api/**)
    // "Chi sono io?": React lo chiama all'apertura del sito per sapere se l'utente è già loggato
    // (200 + profilo) oppure no (401 → pagina di login).
    // Principal = l'utente loggato, che Spring ricava dal cookie e ci passa da solo.
    @GetMapping("/api/v1/auth/me")
    public ProfiloDto me(Principal principal) {
        return utenteService.profilo(principal.getName());
    }

    // POST /api/v1/auth/me/chiave  (serve il login: sta sotto /api/**)
    // Tasto "Genera nuova chiave" in Impostazioni profilo.
    // POST e non GET perché CAMBIA qualcosa nel database (un GET deve solo leggere).
    // L'email la prendiamo dal Principal (cioè dal cookie) e NON dal corpo della richiesta:
    // se la mandasse il browser, chiunque potrebbe scrivere l'email di un altro e cambiargli la chiave.
    @PostMapping("/api/v1/auth/me/chiave")
    public ProfiloDto rigeneraChiave(Principal principal) {
        return utenteService.rigeneraChiave(principal.getName());
    }
}
