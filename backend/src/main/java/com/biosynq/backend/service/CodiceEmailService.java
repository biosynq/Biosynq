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

// I link che mandiamo per email, cioè la conferma della registrazione e la password dimenticata.
// Come funziona: creiamo un codice a caso, nel database salviamo solo la sua impronta (hash),
// e nell'email mandiamo il link col codice vero.
// Quando l'utente apre il link rifacciamo l'impronta del codice che arriva e la cerchiamo nel database.
// È la stessa idea dei token delle stazioni: chi riesce a leggere il database vede solo impronte,
// e con quelle non può confermare niente
@Service
public class CodiceEmailService {

    private static final String TIPO_CONFERMA = "CONFERMA";
    private static final int ORE_VALIDITA_CONFERMA = 24;
    private static final String TIPO_PASSWORD = "PASSWORD";
    // il limite sulle email. "Rimanda l'email" e "Password dimenticata" si possono chiamare senza login,
    // e Brevo gratis manda 300 email al giorno: uno script potrebbe finirle e bloccare le email per tutti
    private static final int MINUTI_TRA_DUE_EMAIL = 1;
    private static final int MAX_EMAIL_AL_GIORNO = 5;   // per ogni utente e per ogni tipo (conferma o password)
    private static final int MINUTI_VALIDITA_PASSWORD = 30;   // dura meno perché con questo link si cambia la password

    private final CodiceEmailRepository codiceEmailRepository;
    private final UtenteRepository utenteRepository;
    private final EmailService emailService;
    private final PasswordEncoder passwordEncoder;   // è BCrypt, serve per salvare la password nuova (come nella registrazione)
    // questi tre arrivano da application.properties con Value (guarda il costruttore)
    private final String indirizzoSito;   // tipo http://localhost:5173 in locale
    private final long modelloConferma;   // i numeri dei due modelli di email su Brevo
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

    // Conferma della registrazione

    // crea un link di conferma per l'utente e glielo manda.
    // se l'email non parte EmailService lancia un'eccezione, e cosa fare lo decide chi ha chiamato
    public void inviaConferma(Utente utente) {
        String codice = creaCodice(utente, TIPO_CONFERMA, OffsetDateTime.now().plusHours(ORE_VALIDITA_CONFERMA));

        // il link porta a una pagina del sito (React) e non al backend, poi è la pagina che chiama conferma()
        String link = indirizzoSito + "/conferma?codice=" + codice;

        // nome, link e ore devono chiamarsi uguale a come li abbiamo scritti nel modello su Brevo ({{ params.nome }} ecc.)
        emailService.invia(utente.getEmail(), modelloConferma, Map.of(
                "nome", nomePerEmail(utente),
                "link", link,
                "ore", ORE_VALIDITA_CONFERMA));
    }

    // l'utente ha aperto il link: se il codice va bene l'account diventa confermato.
    // Transactional perché qui cambiamo due righe (utente e codice): o si salvano tutte e due o nessuna,
    // se qualcosa va storto a metà il database torna com'era
    @Transactional
    public void conferma(String codice) {
        // cerchiamo l'impronta del codice. Se non c'è rispondiamo 400 (richiesta sbagliata):
        // il codice è inventato, è di un altro tipo, oppure è stato cancellato
        CodiceEmail riga = codiceEmailRepository.findByCodiceAndTipo(TokenUtil.hash(codice), TIPO_CONFERMA)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "link non valido"));

        Utente utente = utenteRepository.findById(riga.getIdUtente())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "link non valido"));

        // se è già confermato (magari ha cliccato il link due volte) va bene così, niente errore
        if (utente.getConfermato()) {
            return;
        }

        // 410 (Gone) vuol dire "c'era ma non vale più". È diverso dal 400, così il sito sa che può proporre "Rimanda l'email"
        if (riga.getUsato() || riga.getScadenza().isBefore(OffsetDateTime.now())) {
            throw new ResponseStatusException(HttpStatus.GONE, "link scaduto");
        }

        utente.setConfermato(true);
        riga.setUsato(true);
        utenteRepository.save(utente);
        codiceEmailRepository.save(riga);
    }

    // "Rimanda l'email": manda un link nuovo, però solo se l'email esiste e non è ancora confermata.
    // Negli altri casi non fa niente e il controller risponde ok lo stesso,
    // così nessuno può usare questo indirizzo per scoprire quali email sono registrate
    public void rimandaConferma(String email) {
        utenteRepository.findByEmail(email.trim().toLowerCase())
                .filter(utente -> !utente.getConfermato())    // filter tiene l'utente solo se la condizione è vera
                .filter(utente -> !troppeEmail(utente, TIPO_CONFERMA))
                .ifPresent(this::inviaConferma);              // se dopo i filtri è rimasto qualcuno chiama inviaConferma
    }

    // Password dimenticata

    // manda il link per la nuova password. Come rimandaConferma, se l'email non esiste
    // non fa niente e non lo dice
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

    // la pagina "Nuova password" manda il codice del link e la password scelta.
    // 400 se il link non è valido, 410 se è scaduto o già usato. Transactional come in conferma()
    @Transactional
    public void cambiaPassword(String codice, String nuovaPassword) {
        CodiceEmail riga = codiceEmailRepository.findByCodiceAndTipo(TokenUtil.hash(codice), TIPO_PASSWORD)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "link non valido"));

        if (riga.getUsato() || riga.getScadenza().isBefore(OffsetDateTime.now())) {
            throw new ResponseStatusException(HttpStatus.GONE, "link scaduto");
        }

        Utente utente = utenteRepository.findById(riga.getIdUtente())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "link non valido"));

        utente.setPasswordHash(passwordEncoder.encode(nuovaPassword));   // salviamo l'hash e mai la password vera, come nella registrazione

        // Se l'account non era mai stato confermato, può darsi che l'abbia creato qualcun altro usando
        // l'email di questa persona, e quel qualcuno ha visto la chiave delle stazioni.
        // Allora la cambiamo e quella vecchia non vale più.
        // Se invece l'account era già confermato la chiave non la tocchiamo, perché le stazioni vere
        // ce l'hanno salvata dentro e se si dovessero registrare di nuovo verrebbero rifiutate
        if (!utente.getConfermato()) {
            utente.setChiaveUtenteStazioni(TokenUtil.generaToken());
        }

        // ha aperto un link arrivato a quella casella email, quindi l'email è sua e vale anche come conferma
        utente.setConfermato(true);
        riga.setUsato(true);
        utenteRepository.save(utente);
        codiceEmailRepository.save(riga);
    }

    // Pezzi usati dai metodi sopra

    // il nome da scrivere nell'email, ma senza < e >. L'email è una pagina HTML e il nome lo sceglie chi si registra,
    // quindi senza questo qualcuno potrebbe mettere un link falso al posto del nome e mandarlo a un'altra persona.
    // replaceAll("[<>]", "") sostituisce ogni < o > con niente
    private String nomePerEmail(Utente utente) {
        return utente.getNomeUtente().replaceAll("[<>]", "");
    }

    // dà true se a questo utente abbiamo già mandato troppe email di questo tipo,
    // cioè una nell'ultimo minuto oppure 5 nelle ultime 24 ore.
    // In quel caso non mandiamo niente ma il controller risponde ok lo stesso, così chi chiede
    // non scopre né che l'email è registrata né che c'è un limite
    private boolean troppeEmail(Utente utente, String tipo) {
        OffsetDateTime adesso = OffsetDateTime.now();
        long nellUltimoMinuto = codiceEmailRepository.countByIdUtenteAndTipoAndDataCreazioneAfter(
                utente.getIdUtente(), tipo, adesso.minusMinutes(MINUTI_TRA_DUE_EMAIL));
        long nelleUltime24Ore = codiceEmailRepository.countByIdUtenteAndTipoAndDataCreazioneAfter(
                utente.getIdUtente(), tipo, adesso.minusHours(24));
        return nellUltimoMinuto > 0 || nelleUltime24Ore >= MAX_EMAIL_AL_GIORNO;
    }

    // crea un codice a caso, salva nel database la sua impronta (con tipo e scadenza)
    // e restituisce il codice vero da mettere nel link. Il codice vero non lo salviamo da nessuna parte
    private String creaCodice(Utente utente, String tipo, OffsetDateTime scadenza) {
        String codice = TokenUtil.generaToken();   // 32 caratteri a caso, che si possono mettere in un indirizzo web senza problemi

        CodiceEmail riga = new CodiceEmail();
        riga.setIdUtente(utente.getIdUtente());
        riga.setCodice(TokenUtil.hash(codice));   // nel database va solo l'impronta
        riga.setTipo(tipo);
        riga.setScadenza(scadenza);
        codiceEmailRepository.save(riga);

        return codice;
    }
}
