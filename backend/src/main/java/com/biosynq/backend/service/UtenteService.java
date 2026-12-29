package com.biosynq.backend.service;

import com.biosynq.backend.dto.ProfiloDto;
import com.biosynq.backend.dto.RegistrazioneDto;
import com.biosynq.backend.entity.Abbonamento;
import com.biosynq.backend.entity.Piano;
import com.biosynq.backend.entity.Utente;
import com.biosynq.backend.repository.AbbonamentoRepository;
import com.biosynq.backend.repository.PianoRepository;
import com.biosynq.backend.repository.UtenteRepository;
import com.biosynq.backend.util.TokenUtil;
import org.slf4j.Logger;                    // per scrivere avvisi nel terminale del backend e nei log di Render
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;   // per salvare più cose "tutto o niente"
import org.springframework.web.client.RestClientException;   // l'errore di una chiamata HTTP verso fuori, qui verso Brevo
import org.springframework.web.server.ResponseStatusException;

// Tutto quello che riguarda gli account: registrazione, login, profilo, chiave nuova.
// Con implements UserDetailsService promettiamo a Spring Security che sappiamo cercare un utente
// (è il metodo loadUserByUsername più sotto). È così che il login trova i nostri utenti nel database
@Service
public class UtenteService implements UserDetailsService {

    // il piano che diamo a chi si registra, sempre il Free
    private static final String PIANO_INIZIALE = "Free";

    // il log di questa classe: log.warn(...) scrive una riga di avviso nel terminale con data, ora e nome della classe.
    // È meglio di System.out perché su Render finisce nei log che possiamo andare a leggere
    private static final Logger log = LoggerFactory.getLogger(UtenteService.class);

    private final UtenteRepository utenteRepository;
    private final AbbonamentoRepository abbonamentoRepository;
    private final PianoRepository pianoRepository;

    // BCrypt, quello che trasforma la password in hash. Lo creiamo con @Bean in SicurezzaConfig e Spring ce lo passa qui
    private final PasswordEncoder passwordEncoder;

    // per mandare il link di conferma dopo la registrazione
    private final CodiceEmailService codiceEmailService;

    public UtenteService(UtenteRepository utenteRepository,
                         AbbonamentoRepository abbonamentoRepository,
                         PianoRepository pianoRepository,
                         PasswordEncoder passwordEncoder,
                         CodiceEmailService codiceEmailService) {
        this.utenteRepository = utenteRepository;
        this.abbonamentoRepository = abbonamentoRepository;
        this.pianoRepository = pianoRepository;
        this.passwordEncoder = passwordEncoder;
        this.codiceEmailService = codiceEmailService;
    }

    // Crea un account nuovo. I controlli sulla forma (email giusta, password di almeno 8 caratteri...)
    // li ha già fatti Valid nel controller, qui facciamo solo quelli che hanno bisogno del database.
    // Transactional perché salviamo due righe, utente e abbonamento. Se la seconda non va a buon fine
    // si annulla anche la prima, così non può esistere un utente senza piano
    @Transactional
    public ProfiloDto registra(RegistrazioneDto dati) {

        String email = normalizzaEmail(dati.email());

        // 409 (Conflict) vuol dire "la richiesta va bene, ma va in conflitto con qualcosa che c'è già"
        if (utenteRepository.existsByEmail(email)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "email già registrata");
        }

        Utente utente = new Utente();
        utente.setNomeUtente(dati.nomeUtente().trim());
        utente.setEmail(email);

        // la password vera non si salva mai, solo il suo hash fatto con BCrypt.
        // encode() ci aggiunge da solo un "sale" casuale, quindi due utenti con la stessa password
        // hanno comunque hash diversi (un hash è tipo "$2a$10$N9qo8uLOickgx2ZMRZoMye...")
        utente.setPasswordHash(passwordEncoder.encode(dati.password()));

        // la chiave che l'utente scrive nel portale della stazione: 32 caratteri a caso,
        // fatta con lo stesso generatore dei token delle stazioni (il database ne vuole tra 16 e 128)
        utente.setChiaveUtenteStazioni(TokenUtil.generaToken());

        // l'account non è confermato finché l'utente non apre il link dell'email, e fino ad allora non può fare login
        utente.setConfermato(false);

        // ruolo (AGRICOLTORE) e data_creazione non li mettiamo perché hanno già un valore di default nell'entity
        Utente salvato = utenteRepository.save(utente);

        // ogni utente nuovo parte col piano Free.
        // se nel database la riga del Free non c'è è colpa nostra (non abbiamo lanciato lo script SQL),
        // quindi rispondiamo 500, cioè problema del server e non dell'utente
        Piano free = pianoRepository.findByNome(PIANO_INIZIALE)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "piano Free mancante"));

        Abbonamento abbonamento = new Abbonamento();
        abbonamento.setIdUtente(salvato.getIdUtente());   // l'id dell'utente c'è solo dopo il save di sopra
        abbonamento.setIdPiano(free.getIdPiano());
        // stato (ATTIVO) e data_sottoscrizione (adesso) hanno già il default nell'entity.
        // data_scadenza la lasciamo null perché il Free non scade
        abbonamentoRepository.save(abbonamento);

        // Mandiamo l'email col link di conferma. Se non parte (Brevo non risponde, manca la chiave...)
        // l'account resta creato lo stesso: il sito fa vedere comunque "Controlla la tua email"
        // e l'utente può premere "Rimanda l'email". Buttare via tutta la registrazione per un'email
        // non partita sarebbe peggio, per questo l'errore lo prendiamo col catch e lo scriviamo solo nel log.
        // RestClientException è quando Brevo non risponde o risponde con un errore,
        // IllegalStateException è quando manca la chiave
        try {
            codiceEmailService.inviaConferma(salvato);
        } catch (RestClientException | IllegalStateException e) {
            log.warn("Email di conferma non inviata a {}: {}", salvato.getEmail(), e.getMessage());
        }

        // Nella risposta la chiave delle stazioni non la mettiamo (c'è null). Chi si registra non ha ancora
        // dimostrato che l'email è sua, e se qualcuno usasse l'email di un altro riceverebbe la chiave di quell'account.
        // La chiave si vede solo dopo il login (GET /me), quindi dopo che l'email è stata confermata
        return new ProfiloDto(salvato.getIdUtente(), salvato.getNomeUtente(), salvato.getEmail(),
                null, salvato.getDataCreazione(), free);
    }

    // Questo non lo chiamiamo noi, lo chiama Spring Security durante il login per chiedere
    // "dammi l'utente con questa email".
    // Restituisce un UserDetails, una specie di scheda che Spring sa leggere: email, password_hash e ruolo.
    // Poi la password la confronta Spring con BCrypt (vedi authenticationManager in SicurezzaConfig).
    // Si chiama "Username" perché per Spring il nome con cui si entra è lo username, che per noi è l'email.
    // Override vuol dire che stiamo scrivendo il metodo promesso con implements UserDetailsService
    @Override
    public UserDetails loadUserByUsername(String email) throws UsernameNotFoundException {
        Utente utente = utenteRepository.findByEmail(normalizzaEmail(email))
                .orElseThrow(() -> new UsernameNotFoundException("utente non trovato"));

        return User.withUsername(utente.getEmail())
                .password(utente.getPasswordHash())
                .roles(utente.getRuolo())          // per adesso è sempre AGRICOLTORE
                .build();
    }

    // lo chiama il login dopo aver controllato la password: se l'account non è confermato risponde 403.
    // 403 e non 401 perché la password era giusta, solo che ancora non può entrare.
    // Quando il sito riceve 403 fa vedere "Devi prima confermare la tua email" col bottone "Rimanda l'email"
    public void controllaConfermato(String email) {
        Utente utente = utenteRepository.findByEmail(email)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "utente non trovato"));
        if (!utente.getConfermato()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "email non confermata");
        }
    }

    // il profilo di chi ha fatto il login (il "chi sono io"), già passato dal DTO che toglie le cose segrete
    public ProfiloDto profilo(String email) {
        Utente utente = utenteRepository.findByEmail(email)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "utente non trovato"));
        return profiloConPiano(utente);
    }

    // cambia la chiave delle stazioni dell'utente con una nuova, magari perché pensa che qualcuno l'abbia vista.
    // Da qui in poi con la chiave vecchia non si registrano più stazioni nuove. Quelle già registrate
    // invece continuano ad andare, perché ormai usano il loro token e non la chiave
    public ProfiloDto rigeneraChiave(String email) {
        Utente utente = utenteRepository.findByEmail(email)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "utente non trovato"));

        utente.setChiaveUtenteStazioni(TokenUtil.generaToken());

        // l'utente ha già un id, quindi save() fa una UPDATE della sua riga e non una INSERT
        Utente salvato = utenteRepository.save(utente);

        // rimandiamo il profilo aggiornato così il sito fa vedere subito la chiave nuova
        return profiloConPiano(salvato);
    }

    // Mette insieme il profilo e il piano dell'abbonamento attivo dell'utente.
    // Due passi: prima cerchiamo l'abbonamento ATTIVO dell'utente, poi il piano di quell'abbonamento.
    // flatMap e non map perché findById restituisce già un Optional, e con map avremmo
    // un Optional dentro un altro Optional (una scatola nella scatola).
    // orElse(null): se l'utente non ha un abbonamento attivo, nel JSON "piano" sarà null
    private ProfiloDto profiloConPiano(Utente utente) {
        Piano piano = abbonamentoRepository.findByIdUtenteAndStato(utente.getIdUtente(), "ATTIVO")
                .flatMap(abbonamento -> pianoRepository.findById(abbonamento.getIdPiano()))
                .orElse(null);
        return ProfiloDto.da(utente, piano);
    }

    // l'email sempre in minuscolo e senza spazi, perché "Mario@Esempio.it " e "mario@esempio.it"
    // devono essere la stessa persona, sia quando si registra sia quando fa login
    private String normalizzaEmail(String email) {
        return email.trim().toLowerCase();
    }
}
