package com.biosynq.backend.service;

import com.biosynq.backend.dto.ProfiloDto;
import com.biosynq.backend.dto.RegistrazioneDto;
import com.biosynq.backend.entity.Utente;
import com.biosynq.backend.repository.UtenteRepository;
import com.biosynq.backend.util.TokenUtil;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

// Logica degli account del sito: registrazione, login, profilo, (poi) rigenera chiave.
// "implements UserDetailsService" = promettiamo a Spring Security di saper cercare un utente
// (metodo loadUserByUsername più sotto): è così che il login trova i nostri utenti nel database.
@Service
public class UtenteService implements UserDetailsService {

    private final UtenteRepository utenteRepository;

    // Il cifratore BCrypt creato con @Bean in SicurezzaConfig: Spring ce lo passa qui.
    private final PasswordEncoder passwordEncoder;

    public UtenteService(UtenteRepository utenteRepository, PasswordEncoder passwordEncoder) {
        this.utenteRepository = utenteRepository;
        this.passwordEncoder = passwordEncoder;
    }

    // Crea un nuovo account. I controlli di forma (email valida, password ≥ 8...) li ha già
    // fatti @Valid nel controller: qui restano solo quelli che richiedono il database.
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

        // ruolo (AGRICOLTORE) e data_creazione hanno già il valore di default nell'entity.
        Utente salvato = utenteRepository.save(utente);

        return ProfiloDto.da(salvato);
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

    // Il profilo dell'utente loggato ("chi sono io"), già filtrato dal DTO.
    public ProfiloDto profilo(String email) {
        Utente utente = utenteRepository.findByEmail(email)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "utente non trovato"));
        return ProfiloDto.da(utente);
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
        return ProfiloDto.da(salvato);
    }

    // Email sempre minuscola e senza spazi: "Mario@Esempio.it " e "mario@esempio.it"
    // devono essere la stessa persona, sia alla registrazione sia al login.
    private String normalizzaEmail(String email) {
        return email.trim().toLowerCase();
    }
}
