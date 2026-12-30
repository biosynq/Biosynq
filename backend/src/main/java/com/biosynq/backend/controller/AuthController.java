package com.biosynq.backend.controller;

import com.biosynq.backend.dto.CodiceDto;
import com.biosynq.backend.dto.EmailDto;
import com.biosynq.backend.dto.LoginDto;
import com.biosynq.backend.dto.NuovaPasswordDto;
import com.biosynq.backend.dto.ProfiloDto;
import com.biosynq.backend.dto.RegistrazioneDto;
import com.biosynq.backend.service.CodiceEmailService;
import com.biosynq.backend.service.TentativiLoginService;
import com.biosynq.backend.service.UtenteService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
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
import org.springframework.web.client.RestClientException;
import org.springframework.web.server.ResponseStatusException;

import java.security.Principal;

// Qui ci sono gli indirizzi per entrare nel sito: registrazione, login, "chi sono io",
// conferma dell'email e password dimenticata.
// Il logout (POST /api/v1/auth/logout) qui non c'è perché lo fa Spring da solo (vedi SicurezzaConfig)
@RestController
public class AuthController {

    // il log è una specie di diario del server: log.warn(...) ci scrive una riga di avviso.
    // su Render si legge dal pannello, alla voce Logs.
    // static vuol dire che ce n'è uno solo per tutta la classe
    private static final Logger log = LoggerFactory.getLogger(AuthController.class);

    private final UtenteService utenteService;

    // è quello che controlla email e password, lo creiamo con @Bean in SicurezzaConfig
    private final AuthenticationManager authenticationManager;

    // dove salviamo chi ha fatto il login: nella sessione, cioè una specie di scheda tenuta sul server
    // e collegata al cookie del browser
    private final SecurityContextRepository archivioSessioni = new HttpSessionSecurityContextRepository();

    // per i link che mandiamo per email (conferma della registrazione e nuova password)
    private final CodiceEmailService codiceEmailService;

    // conta le password sbagliate: dopo 5 errori l'account resta bloccato per 15 minuti
    private final TentativiLoginService tentativiLogin;

    // tutte queste cose ce le passa Spring nel costruttore, come negli altri controller
    public AuthController(UtenteService utenteService, AuthenticationManager authenticationManager,
                          CodiceEmailService codiceEmailService, TentativiLoginService tentativiLogin) {
        this.utenteService = utenteService;
        this.authenticationManager = authenticationManager;
        this.codiceEmailService = codiceEmailService;
        this.tentativiLogin = tentativiLogin;
    }

    // POST /api/v1/auth/registrazione, si può chiamare senza login (vedi SicurezzaConfig).
    // Valid fa partire prima i controlli scritti in RegistrazioneDto (NotBlank, Email...),
    // e con ResponseStatus(CREATED) se va tutto bene risponde 201 "creato" invece del solito 200
    @PostMapping("/api/v1/auth/registrazione")
    @ResponseStatus(HttpStatus.CREATED)
    public ProfiloDto registrazione(@Valid @RequestBody RegistrazioneDto dati) {
        return utenteService.registra(dati);
    }

    // POST /api/v1/auth/login, anche questo senza login ovviamente.
    // Se email e password sono giuste crea la sessione: il browser riceve il cookie JSESSIONID
    // e poi lo rimanda da solo a ogni richiesta, così il server sa chi è. Risponde col profilo, come la registrazione.
    // L'abbiamo messo nel controller e non nel service perché deve lavorare con la richiesta
    // e la risposta HTTP (per il cookie). HttpServletRequest e HttpServletResponse sono proprio
    // la richiesta e la risposta così come arrivano, Spring ce le passa se le mettiamo tra i parametri
    @PostMapping("/api/v1/auth/login")
    public ProfiloDto login(@Valid @RequestBody LoginDto dati,
                            HttpServletRequest request, HttpServletResponse response) {

        // prima di tutto: questo account ha sbagliato troppe password ultimamente?
        // se sì risponde 429 e ci fermiamo qui, senza neanche guardare la password (vedi TentativiLoginService)
        tentativiLogin.controlla(dati.email());

        // poi controlliamo email e password. authenticate cerca l'utente (con loadUserByUsername)
        // e confronta la password con BCrypt. Se qualcosa non va lancia un'AuthenticationException,
        // che prendiamo nel catch qui sotto
        Authentication autenticazione;
        try {
            autenticazione = authenticationManager.authenticate(
                    UsernamePasswordAuthenticationToken.unauthenticated(dati.email(), dati.password()));
        } catch (AuthenticationException e) {
            tentativiLogin.errore(dati.email());   // segniamo un errore in più per questo account
            // il messaggio è lo stesso sia se l'email non esiste sia se la password è sbagliata,
            // così chi prova a indovinare non riesce a capire quali email sono registrate.
            // throw interrompe il metodo e Spring risponde 401 con questo messaggio
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "email o password errati");
        }
        // se siamo arrivati qui la password è giusta, quindi gli errori di prima si azzerano
        tentativiLogin.riuscito(dati.email());

        // la password va bene, ma l'email è stata confermata? se no risponde 403 e la sessione non viene creata.
        // questo controllo l'abbiamo messo dopo la password apposta, sennò chi sbaglia password
        // capirebbe comunque se l'account esiste
        utenteService.controllaConfermato(autenticazione.getName());

        // se il browser aveva già una sessione (magari da un login di prima) la buttiamo e ne facciamo una nuova.
        // un numero di sessione vecchio, che magari qualcuno ha copiato, non deve diventare buono dopo il login
        HttpSession vecchia = request.getSession(false);   // con false prende quella che c'è, senza crearne una nuova
        if (vecchia != null) {
            vecchia.invalidate();
        }

        // ora scriviamo "è collegato l'utente X" e lo salviamo nella sessione.
        // è proprio questo passaggio che fa arrivare il cookie JSESSIONID nella risposta
        SecurityContext contesto = SecurityContextHolder.createEmptyContext();
        contesto.setAuthentication(autenticazione);
        SecurityContextHolder.setContext(contesto);
        archivioSessioni.saveContext(contesto, request, response);

        // getName() dà lo "username" dell'utente, che per noi è l'email
        return utenteService.profilo(autenticazione.getName());
    }

    // GET /api/v1/auth/me, il "chi sono io?". Qui serve il login.
    // React lo chiama appena si apre il sito per sapere se l'utente è già collegato:
    // se sì riceve 200 col profilo, se no 401 e il sito porta alla pagina di login.
    // Principal è l'utente collegato, Spring lo ricava dal cookie e ce lo passa da solo
    @GetMapping("/api/v1/auth/me")
    public ProfiloDto me(Principal principal) {
        return utenteService.profilo(principal.getName());
    }

    // POST /api/v1/auth/me/chiave, il tasto "Genera nuova chiave" nelle impostazioni del profilo. Serve il login.
    // È POST e non GET perché cambia qualcosa nel database, un GET dovrebbe solo leggere.
    // L'email la prendiamo dal Principal (quindi dal cookie) e non da quello che manda il browser,
    // sennò chiunque potrebbe mettere l'email di un altro e cambiargli la chiave
    @PostMapping("/api/v1/auth/me/chiave")
    public ProfiloDto rigeneraChiave(Principal principal) {
        return utenteService.rigeneraChiave(principal.getName());
    }

    // POST /api/v1/auth/conferma, senza login perché chi apre il link dall'email non è ancora entrato.
    // La pagina /conferma del sito prende il codice dall'indirizzo e lo manda qui.
    // Risponde 204 se l'account è confermato, 400 se il link non è valido,
    // 410 se il link è scaduto (e allora il sito propone "Rimanda l'email")
    @PostMapping("/api/v1/auth/conferma")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void conferma(@Valid @RequestBody CodiceDto dati) {
        codiceEmailService.conferma(dati.codice());
    }

    // POST /api/v1/auth/rimanda-conferma, senza login perché chi non ha confermato non può entrare.
    // Risponde 204 anche se l'email non esiste o è già confermata (vedi CodiceEmailService.rimandaConferma).
    // L'unico errore è 503 (servizio non disponibile), quando l'email era giusta ma Brevo non è riuscito
    // a mandarla. Così il sito può scrivere "riprova più tardi" invece di "email inviata".
    // Il catch prende due tipi di errore insieme, la | vuol dire "oppure"
    @PostMapping("/api/v1/auth/rimanda-conferma")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void rimandaConferma(@Valid @RequestBody EmailDto dati) {
        try {
            codiceEmailService.rimandaConferma(dati.email());
        } catch (RestClientException | IllegalStateException e) {
            log.warn("Brevo: email di conferma non inviata: {}", e.getMessage());   // nel log non scriviamo l'email dell'utente, per privacy
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "email non inviata");
        }
    }

    // POST /api/v1/auth/password-dimenticata, senza login perché chi l'ha dimenticata non può entrare.
    // Funziona come rimanda-conferma: risponde sempre 204, e 503 solo se l'email era giusta ma non è partita
    @PostMapping("/api/v1/auth/password-dimenticata")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void passwordDimenticata(@Valid @RequestBody EmailDto dati) {
        try {
            codiceEmailService.inviaRecuperoPassword(dati.email());
        } catch (RestClientException | IllegalStateException e) {
            log.warn("Brevo: email per la nuova password non inviata: {}", e.getMessage());
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "email non inviata");
        }
    }

    // POST /api/v1/auth/nuova-password, senza login.
    // Risponde 204 se la password è cambiata, 400 se il link non è valido o la password non rispetta
    // le regole, 410 se il link è scaduto
    @PostMapping("/api/v1/auth/nuova-password")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void nuovaPassword(@Valid @RequestBody NuovaPasswordDto dati) {
        codiceEmailService.cambiaPassword(dati.codice(), dati.password());
    }
}
