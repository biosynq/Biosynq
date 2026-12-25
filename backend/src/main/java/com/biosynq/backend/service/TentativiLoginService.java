package com.biosynq.backend.service;

import com.biosynq.backend.repository.UtenteRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.time.Duration;
import java.time.Instant;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

// Limite ai tentativi di login: dopo 5 password sbagliate sullo stesso account, quell'account
// rifiuta i tentativi per 15 minuti (429 "troppe richieste"). Così nessuno può provare password a raffica.
// Si conta PER EMAIL e non per indirizzo IP: su Render le richieste passano da un intermediario
// (Cloudflare) e il backend vedrebbe lo stesso IP per tutti, bloccando anche chi non c'entra.
// I conteggi stanno in memoria: se il server si riavvia ripartono da zero (va bene per il prototipo).
@Service
public class TentativiLoginService {

    private static final int MAX_ERRORI = 5;
    private static final Duration FINESTRA = Duration.ofMinutes(15);

    // Lo "stato" di un account. record = una piccola classe con soli dati, che non si modifica:
    // a ogni errore se ne crea una nuova al posto della vecchia.
    //   errori       = password sbagliate finora
    //   primoErrore  = quando è iniziato il conto (dopo 15 minuti si riparte da zero)
    //   bloccatoFino = fino a quando l'account rifiuta i tentativi (null = non bloccato)
    private record Conteggio(int errori, Instant primoErrore, Instant bloccatoFino) {}

    // email → conteggio. ConcurrentHashMap = una mappa che regge più richieste nello stesso istante
    // (due login contemporanei non si "pestano i piedi").
    private final Map<String, Conteggio> conteggi = new ConcurrentHashMap<>();

    private final UtenteRepository utenteRepository;

    public TentativiLoginService(UtenteRepository utenteRepository) {
        this.utenteRepository = utenteRepository;
    }

    // Da chiamare PRIMA di controllare la password: se l'account è bloccato, 429 e la password non si guarda nemmeno.
    public void controlla(String email) {
        Conteggio c = conteggi.get(chiave(email));
        if (c != null && c.bloccatoFino() != null && Instant.now().isBefore(c.bloccatoFino())) {
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS, "troppi tentativi, riprova più tardi");
        }
    }

    // Da chiamare quando la password è sbagliata.
    public void errore(String email) {
        String chiave = chiave(email);
        // Si contano solo gli account che esistono: così la mappa non può crescere all'infinito
        // con email inventate (che riempirebbero la memoria del server, 512 MB su Render).
        if (!utenteRepository.existsByEmail(chiave)) {
            return;
        }
        Instant adesso = Instant.now();
        // compute = "leggi il valore attuale e sostituiscilo con quello nuovo", tutto in un colpo solo
        // anche se arrivano due richieste insieme. c = il conteggio di prima (null se non c'era).
        conteggi.compute(chiave, (k, c) -> {
            if (c == null || scaduto(c, adesso)) {
                return new Conteggio(1, adesso, null);   // primo errore (o i vecchi sono scaduti): si riparte da 1
            }
            int errori = c.errori() + 1;
            // Al 5° errore scatta il blocco di 15 minuti.
            Instant blocco = errori >= MAX_ERRORI ? adesso.plus(FINESTRA) : null;
            return new Conteggio(errori, c.primoErrore(), blocco);
        });
    }

    // Da chiamare quando la password è giusta: gli errori di prima non contano più.
    public void riuscito(String email) {
        conteggi.remove(chiave(email));
    }

    // Un conteggio è "scaduto" quando il blocco è finito, oppure (se non c'era blocco)
    // quando sono passati 15 minuti dal primo errore.
    private boolean scaduto(Conteggio c, Instant adesso) {
        Instant fine = c.bloccatoFino() != null ? c.bloccatoFino() : c.primoErrore().plus(FINESTRA);
        return adesso.isAfter(fine);
    }

    // Stessa forma dell'email salvata nel database: minuscola e senza spazi.
    // Locale.ROOT = regole "neutre": in alcune lingue (es. turco) toLowerCase cambierebbe la "I" in modo diverso.
    private String chiave(String email) {
        return email.trim().toLowerCase(Locale.ROOT);
    }
}
