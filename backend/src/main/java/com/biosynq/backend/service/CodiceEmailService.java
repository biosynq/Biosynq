package com.biosynq.backend.service;

import com.biosynq.backend.entity.CodiceEmail;
import com.biosynq.backend.entity.Utente;
import com.biosynq.backend.repository.CodiceEmailRepository;
import com.biosynq.backend.repository.UtenteRepository;
import com.biosynq.backend.util.TokenUtil;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.OffsetDateTime;
import java.util.Map;

// I link mandati per email: CONFERMA della registrazione e PASSWORD dimenticata.
// Il giro: crea un codice casuale → salva la sua IMPRONTA nel database → manda il link col codice in chiaro.
// Quando l'utente apre il link, rifacciamo l'impronta del codice ricevuto e la cerchiamo nel database.
// Stessa idea dei token delle stazioni: chi legge il database vede solo impronte, inutili per confermare.
@Service
public class CodiceEmailService {

    private static final String TIPO_CONFERMA = "CONFERMA";
    private static final int ORE_VALIDITA_CONFERMA = 24;
    private static final String TIPO_PASSWORD = "PASSWORD";
    // LIMITE SULLE EMAIL: "Rimanda l'email" e "Password dimenticata" si possono chiamare senza login.
    // Brevo gratuito manda 300 email al giorno: uno script potrebbe finirle e bloccare le email di tutti.
    private static final int MINUTI_TRA_DUE_EMAIL = 1;
    private static final int MAX_EMAIL_AL_GIORNO = 5;   // per utente e per tipo (conferma, password)
    private static final int MINUTI_VALIDITA_PASSWORD = 30;   // più breve: chi ha il link può cambiare la password

    private final CodiceEmailRepository codiceEmailRepository;
    private final UtenteRepository utenteRepository;
    private final EmailService emailService;
    private final PasswordEncoder passwordEncoder;   // BCrypt, per salvare la password nuova (come la registrazione)
    private final String indirizzoSito;   // es. http://localhost:5173 (da application.properties)
    private final long modelloConferma;   // i numeri dei due modelli su Brevo (da application.properties)
    private final long modelloPassword;

    public CodiceEmailService(CodiceEmailRepository codiceEmailRepository,
                              UtenteRepository utenteRepository,
                              EmailService emailService,
                              PasswordEncoder passwordEncoder,
                              @Value("${sito.indirizzo}") String indirizzoSito,
                              @Value("${brevo.modello.conferma}") long modelloConferma,
                              @Value("${brevo.modello.password}") long modelloPassword) {
        this.codiceEmailRepository = codiceEmailRepository;
        this.utenteRepository = utenteRepository;
        this.emailService = emailService;
        this.passwordEncoder = passwordEncoder;
        this.indirizzoSito = indirizzoSito;
        this.modelloConferma = modelloConferma;
        this.modelloPassword = modelloPassword;
    }

    // ---------- CONFERMA DELLA REGISTRAZIONE ----------

    // Crea un link di conferma per l'utente e glielo manda.
    // Se l'email non parte, EmailService lancia un'eccezione: decide chi chiama cosa fare.
    public void inviaConferma(Utente utente) {
        String codice = creaCodice(utente, TIPO_CONFERMA, OffsetDateTime.now().plusHours(ORE_VALIDITA_CONFERMA));

        // Il link porta a una pagina del SITO (React), non al backend: sarà la pagina a chiamare conferma().
        String link = indirizzoSito + "/conferma?codice=" + codice;

        // I nomi (nome, link, ore) sono gli stessi scritti nel modello di Brevo: {{ params.nome }}, ...
        emailService.invia(utente.getEmail(), modelloConferma, Map.of(
                "nome", nomePerEmail(utente),
                "link", link,
                "ore", ORE_VALIDITA_CONFERMA));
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
                .filter(utente -> !troppeEmail(utente, TIPO_CONFERMA))
                .ifPresent(this::inviaConferma);              // ifPresent: chiama inviaConferma solo se è rimasto qualcuno
    }

    // ---------- PASSWORD DIMENTICATA ----------

    // "Mandami il link": come rimandaConferma, non fa niente (e non lo dice) se l'email non esiste.
    public void inviaRecuperoPassword(String email) {
        utenteRepository.findByEmail(email.trim().toLowerCase())
                .filter(utente -> !troppeEmail(utente, TIPO_PASSWORD))
                .ifPresent(utente -> {
            String codice = creaCodice(utente, TIPO_PASSWORD,
                    OffsetDateTime.now().plusMinutes(MINUTI_VALIDITA_PASSWORD));
            String link = indirizzoSito + "/nuova-password?codice=" + codice;

            emailService.invia(utente.getEmail(), modelloPassword, Map.of(
                    "nome", nomePerEmail(utente),
                    "link", link,
                    "minuti", MINUTI_VALIDITA_PASSWORD));
        });
    }

    // La pagina "Nuova password" manda il codice del link e la password scelta.
    // 400 = link non valido; 410 = scaduto o già usato.
    @Transactional
    public void cambiaPassword(String codice, String nuovaPassword) {
        CodiceEmail riga = codiceEmailRepository.findByCodiceAndTipo(TokenUtil.hash(codice), TIPO_PASSWORD)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "link non valido"));

        if (riga.getUsato() || riga.getScadenza().isBefore(OffsetDateTime.now())) {
            throw new ResponseStatusException(HttpStatus.GONE, "link scaduto");
        }

        Utente utente = utenteRepository.findById(riga.getIdUtente())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "link non valido"));

        utente.setPasswordHash(passwordEncoder.encode(nuovaPassword));   // mai in chiaro, come alla registrazione

        // Account MAI confermato: potrebbe averlo creato qualcun altro con l'email di questa persona,
        // e chi lo ha creato ha visto la chiave delle stazioni. La cambiamo, così quella vecchia non vale più.
        // Se invece l'account era già confermato la chiave NON si tocca: le stazioni vere l'hanno salvata
        // dentro e, se dovessero registrarsi di nuovo, verrebbero rifiutate.
        if (!utente.getConfermato()) {
            utente.setChiaveUtenteStazioni(TokenUtil.generaToken());
        }

        // Ha aperto un link arrivato a quella casella: l'email è sua, quindi vale anche come conferma.
        utente.setConfermato(true);
        riga.setUsato(true);
        utenteRepository.save(utente);
        codiceEmailRepository.save(riga);
    }

    // ---------- PEZZI IN COMUNE ----------

    // Il nome da scrivere nell'email, senza < e >. L'email è una pagina HTML e il nome lo sceglie chi si registra:
    // senza questo controllo qualcuno potrebbe mettere un link falso al posto del nome e mandarlo a un'altra persona.
    private String nomePerEmail(Utente utente) {
        return utente.getNomeUtente().replaceAll("[<>]", "");
    }

    // true se a questo utente abbiamo già mandato troppe email di questo tipo:
    // una nell'ultimo minuto, oppure 5 nelle ultime 24 ore.
    // In quel caso non mandiamo niente, e il controller risponde comunque "ok": chi chiede non scopre
    // né che l'email è registrata né che c'è un limite.
    private boolean troppeEmail(Utente utente, String tipo) {
        OffsetDateTime adesso = OffsetDateTime.now();
        long nellUltimoMinuto = codiceEmailRepository.countByIdUtenteAndTipoAndDataCreazioneAfter(
                utente.getIdUtente(), tipo, adesso.minusMinutes(MINUTI_TRA_DUE_EMAIL));
        long nelleUltime24Ore = codiceEmailRepository.countByIdUtenteAndTipoAndDataCreazioneAfter(
                utente.getIdUtente(), tipo, adesso.minusHours(24));
        return nellUltimoMinuto > 0 || nelleUltime24Ore >= MAX_EMAIL_AL_GIORNO;
    }

    // Crea un codice casuale, salva nel database la sua IMPRONTA (con tipo e scadenza)
    // e restituisce il codice IN CHIARO, da mettere nel link. Il codice in chiaro non viene salvato da nessuna parte.
    private String creaCodice(Utente utente, String tipo, OffsetDateTime scadenza) {
        String codice = TokenUtil.generaToken();   // 32 caratteri casuali, già "sicuri" dentro un indirizzo web

        CodiceEmail riga = new CodiceEmail();
        riga.setIdUtente(utente.getIdUtente());
        riga.setCodice(TokenUtil.hash(codice));   // nel database SOLO l'impronta
        riga.setTipo(tipo);
        riga.setScadenza(scadenza);
        codiceEmailRepository.save(riga);

        return codice;
    }
}
