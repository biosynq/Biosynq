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
import org.slf4j.Logger;                    // per scrivere avvisi nel terminale del backend (e nei log di Render)
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;   // "tutto o niente" sulle scritture
import org.springframework.web.client.RestClientException;   // errore di una chiamata HTTP verso fuori (qui: Brevo)
import org.springframework.web.server.ResponseStatusException;

// Logica degli account del sito: registrazione, login, profilo, (poi) rigenera chiave.
// "implements UserDetailsService" = promettiamo a Spring Security di saper cercare un utente
// (metodo loadUserByUsername più sotto): è così che il login trova i nostri utenti nel database.
@Service
public class UtenteService implements UserDetailsService {

    // Il piano che riceve chi si registra (deciso il 9/12: utente nuovo → Free).
    private static final String PIANO_INIZIALE = "Free";

    // Il "registro" di questa classe: log.warn(...) scrive una riga di avviso nel terminale,
    // con data, ora e nome della classe. Meglio di System.out: su Render finisce nei log consultabili.
    private static final Logger log = LoggerFactory.getLogger(UtenteService.class);

    private final UtenteRepository utenteRepository;
    private final AbbonamentoRepository abbonamentoRepository;
    private final PianoRepository pianoRepository;

    // Il cifratore BCrypt creato con @Bean in SicurezzaConfig: Spring ce lo passa qui.
    private final PasswordEncoder passwordEncoder;

    // Per mandare il link di conferma dopo la registrazione.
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

    // Crea un nuovo account. I controlli di forma (email valida, password ≥ 8...) li ha già
    // fatti @Valid nel controller: qui restano solo quelli che richiedono il database.
    // @Transactional: si salvano DUE righe (utente + abbonamento). Se la seconda fallisce,
    // si annulla anche la prima → non può esistere un utente senza piano.
    @Transactional
    public ProfiloDto registra(RegistrazioneDto dati) {

        String email = normalizzaEmail(dati.email());

        // 409 Conflict = "la richiesta è giusta, ma è in conflitto con ciò che esiste già".
        if (utenteRepository.existsByEmail(email)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "email già registrata");
        }

        Utente utente = new Utente();
        utente.setNomeUtente(dati.nomeUtente().trim());
        utente.setEmail(email);

        // La password in chiaro non si salva MAI: solo l'hash BCrypt.
        // encode() aggiunge da solo un "sale" casuale: due utenti con la stessa password
        // hanno hash diversi, es. "$2a$10$N9qo8uLOickgx2ZMRZoMye...".
        utente.setPasswordHash(passwordEncoder.encode(dati.password()));

        // La chiave da scrivere nel portale della stazione: 32 caratteri casuali,
        // stesso generatore dei token delle stazioni (il database ne chiede 16–128).
        utente.setChiaveUtenteStazioni(TokenUtil.generaToken());

        // Account NON confermato finché non apre il link dell'email (login bloccato fino ad allora).
        utente.setConfermato(false);

        // ruolo (AGRICOLTORE) e data_creazione hanno già il valore di default nell'entity.
        Utente salvato = utenteRepository.save(utente);

        // Ogni utente nuovo parte con il piano Free.
        // Se nel database la riga "Free" non c'è, è un errore nostro (script SQL non lanciato):
        // 500 = "problema del server", non dell'utente.
        Piano free = pianoRepository.findByNome(PIANO_INIZIALE)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "piano Free mancante"));

        Abbonamento abbonamento = new Abbonamento();
        abbonamento.setIdUtente(salvato.getIdUtente());   // l'id esiste solo DOPO il save dell'utente
        abbonamento.setIdPiano(free.getIdPiano());
        // stato (ATTIVO) e data_sottoscrizione (adesso) hanno già il valore di default nell'entity;
        // data_scadenza resta null = il Free non scade.
        abbonamentoRepository.save(abbonamento);

        // Email con il link di conferma. Se non parte (Brevo irraggiungibile, chiave mancante...)
        // l'account resta creato lo stesso: il sito mostra comunque "Controlla la tua email",
        // e l'utente può premere "Rimanda l'email". Annullare tutta la registrazione per un'email
        // non partita sarebbe peggio. Per questo l'errore lo "catturiamo" e lo scriviamo solo nel log.
        // RestClientException = Brevo non risponde o risponde con un errore; IllegalStateException = chiave mancante.
        try {
            codiceEmailService.inviaConferma(salvato);
        } catch (RestClientException | IllegalStateException e) {
            log.warn("Email di conferma non inviata a {}: {}", salvato.getEmail(), e.getMessage());
        }

        // Risposta SENZA la chiave delle stazioni (null). Chi si registra non ha ancora dimostrato che
        // l'email è sua: se qualcuno usasse l'email di un altro, riceverebbe la chiave di quell'account.
        // La chiave si vede solo dopo il login (GET /me), cioè dopo la conferma dell'email.
        return new ProfiloDto(salvato.getIdUtente(), salvato.getNomeUtente(), salvato.getEmail(),
                null, salvato.getDataCreazione(), free);
    }

    // Lo chiama SPRING SECURITY durante il login (non noi): "dammi l'utente con questa email".
    // Restituisce un UserDetails = la "scheda" che Spring sa leggere: email, password_hash e ruolo.
    // Il confronto della password lo fa poi Spring con BCrypt (vedi authenticationManager in SicurezzaConfig).
    // Si chiama "Username" perché per Spring il nome di login è lo username: per noi è l'email.
    @Override
    public UserDetails loadUserByUsername(String email) throws UsernameNotFoundException {
        Utente utente = utenteRepository.findByEmail(normalizzaEmail(email))
                .orElseThrow(() -> new UsernameNotFoundException("utente non trovato"));

        return User.withUsername(utente.getEmail())
                .password(utente.getPasswordHash())
                .roles(utente.getRuolo())          // per ora sempre AGRICOLTORE
                .build();
    }

    // Chiamato dal login DOPO il controllo della password: se l'account non è confermato, 403.
    // 403 e non 401: la password era giusta, ma l'accesso non è ancora permesso.
    // Il sito, col 403, mostra "Devi prima confermare la tua email" e il bottone "Rimanda l'email".
    public void controllaConfermato(String email) {
        Utente utente = utenteRepository.findByEmail(email)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "utente non trovato"));
        if (!utente.getConfermato()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "email non confermata");
        }
    }

    // Il profilo dell'utente loggato ("chi sono io"), già filtrato dal DTO.
    public ProfiloDto profilo(String email) {
        Utente utente = utenteRepository.findByEmail(email)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "utente non trovato"));
        return profiloConPiano(utente);
    }

    // Sostituisce la chiave stazioni dell'utente con una nuova (es. se teme che qualcuno l'abbia vista).
    // Da questo momento la vecchia chiave non registra più stazioni nuove; le stazioni GIÀ registrate
    // continuano a funzionare, perché ormai usano il loro token e non la chiave.
    public ProfiloDto rigeneraChiave(String email) {
        Utente utente = utenteRepository.findByEmail(email)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "utente non trovato"));

        utente.setChiaveUtenteStazioni(TokenUtil.generaToken());

        // L'utente ha già un id → save() fa un UPDATE della sua riga, non un INSERT.
        Utente salvato = utenteRepository.save(utente);

        // Restituiamo il profilo aggiornato: il sito mostra subito la chiave nuova.
        return profiloConPiano(salvato);
    }

    // Costruisce il profilo insieme al piano dell'abbonamento ATTIVO dell'utente.
    // Due passi: utente → suo abbonamento ATTIVO → piano di quell'abbonamento.
    // flatMap invece di map perché findById restituisce già un Optional (niente "scatola nella scatola").
    // orElse(null): se l'utente non ha un abbonamento attivo, il campo "piano" del JSON sarà null.
    private ProfiloDto profiloConPiano(Utente utente) {
        Piano piano = abbonamentoRepository.findByIdUtenteAndStato(utente.getIdUtente(), "ATTIVO")
                .flatMap(abbonamento -> pianoRepository.findById(abbonamento.getIdPiano()))
                .orElse(null);
        return ProfiloDto.da(utente, piano);
    }

    // Email sempre minuscola e senza spazi: "Mario@Esempio.it " e "mario@esempio.it"
    // devono essere la stessa persona, sia alla registrazione sia al login.
    private String normalizzaEmail(String email) {
        return email.trim().toLowerCase();
    }
}
