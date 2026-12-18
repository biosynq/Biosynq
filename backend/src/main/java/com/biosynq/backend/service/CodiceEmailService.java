package com.biosynq.backend.service;

import com.biosynq.backend.entity.CodiceEmail;
import com.biosynq.backend.entity.Utente;
import com.biosynq.backend.repository.CodiceEmailRepository;
import com.biosynq.backend.repository.UtenteRepository;
import com.biosynq.backend.util.TokenUtil;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.OffsetDateTime;

// I link mandati per email: per ora la CONFERMA della registrazione (poi la password dimenticata).
// Il giro: crea un codice casuale → salva la sua IMPRONTA nel database → manda il link col codice in chiaro.
// Quando l'utente apre il link, rifacciamo l'impronta del codice ricevuto e la cerchiamo nel database.
// Stessa idea dei token delle stazioni: chi legge il database vede solo impronte, inutili per confermare.
@Service
public class CodiceEmailService {

    private static final String TIPO_CONFERMA = "CONFERMA";
    private static final int ORE_VALIDITA_CONFERMA = 24;

    private final CodiceEmailRepository codiceEmailRepository;
    private final UtenteRepository utenteRepository;
    private final EmailService emailService;
    private final String indirizzoSito;   // es. http://localhost:5173 (da application.properties)

    public CodiceEmailService(CodiceEmailRepository codiceEmailRepository,
                              UtenteRepository utenteRepository,
                              EmailService emailService,
                              @Value("${sito.indirizzo}") String indirizzoSito) {
        this.codiceEmailRepository = codiceEmailRepository;
        this.utenteRepository = utenteRepository;
        this.emailService = emailService;
        this.indirizzoSito = indirizzoSito;
    }

    // Crea un link di conferma per l'utente e glielo manda.
    // Se l'email non parte, EmailService lancia un'eccezione: decide chi chiama cosa fare.
    public void inviaConferma(Utente utente) {
        String codice = TokenUtil.generaToken();   // 32 caratteri casuali, già "sicuri" dentro un indirizzo web

        CodiceEmail riga = new CodiceEmail();
        riga.setIdUtente(utente.getIdUtente());
        riga.setCodice(TokenUtil.hash(codice));   // nel database SOLO l'impronta
        riga.setTipo(TIPO_CONFERMA);
        riga.setScadenza(OffsetDateTime.now().plusHours(ORE_VALIDITA_CONFERMA));
        codiceEmailRepository.save(riga);

        // Il link porta a una pagina del SITO (React), non al backend: sarà la pagina a chiamare conferma().
        String link = indirizzoSito + "/conferma?codice=" + codice;

        // """ ... """ = "blocco di testo" di Java: si scrive su più righe così come apparirà.
        // formatted(...) mette i valori al posto dei %s, nell'ordine.
        String testo = """
                Ciao %s,

                per attivare il tuo account BIOSYNQ apri questo link:
                %s

                Il link vale %d ore. Se non ti sei registrato tu, ignora questa email.

                Il team BIOSYNQ
                """.formatted(utente.getNomeUtente(), link, ORE_VALIDITA_CONFERMA);

        emailService.invia(utente.getEmail(), "Conferma il tuo account BIOSYNQ", testo);
    }

    // L'utente ha aperto il link: se il codice è valido, l'account diventa confermato.
    // @Transactional: si aggiornano DUE righe (utente e codice), tutto o niente.
    @Transactional
    public void conferma(String codice) {
        // 400 = "la richiesta non va bene": codice inventato, di un altro tipo o cancellato.
        CodiceEmail riga = codiceEmailRepository.findByCodiceAndTipo(TokenUtil.hash(codice), TIPO_CONFERMA)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "link non valido"));

        Utente utente = utenteRepository.findById(riga.getIdUtente())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "link non valido"));

        // Già confermato (es. ha cliccato il link due volte): va bene così, nessun errore.
        if (utente.getConfermato()) {
            return;
        }

        // 410 Gone = "c'era, ma non vale più". Diverso dal 400, così il sito può proporre "Rimanda l'email".
        if (riga.getUsato() || riga.getScadenza().isBefore(OffsetDateTime.now())) {
            throw new ResponseStatusException(HttpStatus.GONE, "link scaduto");
        }

        utente.setConfermato(true);
        riga.setUsato(true);
        utenteRepository.save(utente);
        codiceEmailRepository.save(riga);
    }

    // "Rimanda l'email": un link nuovo, ma SOLO se l'email esiste e non è ancora confermata.
    // In tutti gli altri casi non fa niente, e il controller risponde comunque "ok":
    // così nessuno può usare questo indirizzo per scoprire quali email sono registrate.
    public void rimandaConferma(String email) {
        utenteRepository.findByEmail(email.trim().toLowerCase())
                .filter(utente -> !utente.getConfermato())    // filter: tiene l'utente solo se la condizione è vera
                .ifPresent(this::inviaConferma);              // ifPresent: chiama inviaConferma solo se è rimasto qualcuno
    }
}
