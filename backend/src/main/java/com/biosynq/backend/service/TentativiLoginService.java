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

// Il limite ai tentativi di login. Dopo 5 password sbagliate sullo stesso account, per 15 minuti
// quell'account rifiuta i tentativi e risponde 429 (troppe richieste). Così nessuno può provare password a raffica.
// Contiamo per email e non per indirizzo IP, perché su Render le richieste passano da Cloudflare
// e il backend vedrebbe lo stesso IP per tutti: bloccheremmo anche gente che non c'entra.
// I conteggi li teniamo in memoria, quindi se il server si riavvia ripartono da zero. Per il prototipo va bene
@Service
public class TentativiLoginService {

    // static final: costanti, uguali per tutti e che non cambiano mai
    private static final int MAX_ERRORI = 5;
    private static final Duration FINESTRA = Duration.ofMinutes(15);

    // Come sta messo un account. È un record, quindi non si può modificare:
    // a ogni errore ne creiamo uno nuovo che prende il posto del vecchio.
    // errori sono le password sbagliate finora, primoErrore è quando è iniziato il conto
    // (dopo 15 minuti si riparte da zero), bloccatoFino è fino a quando l'account è bloccato (null se non lo è)
    private record Conteggio(int errori, Instant primoErrore, Instant bloccatoFino) {}

    // una mappa che a ogni email associa il suo conteggio.
    // ConcurrentHashMap è una mappa che funziona anche con più richieste nello stesso momento,
    // così due login fatti insieme non si pestano i piedi
    private final Map<String, Conteggio> conteggi = new ConcurrentHashMap<>();

    private final UtenteRepository utenteRepository;

    public TentativiLoginService(UtenteRepository utenteRepository) {
        this.utenteRepository = utenteRepository;
    }

    // va chiamato prima di controllare la password: se l'account è bloccato risponde 429
    // e la password non la guardiamo neanche
    public void controlla(String email) {
        Conteggio c = conteggi.get(chiave(email));
        if (c != null && c.bloccatoFino() != null && Instant.now().isBefore(c.bloccatoFino())) {
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS, "troppi tentativi, riprova più tardi");
        }
    }

    // va chiamato quando la password è sbagliata
    public void errore(String email) {
        String chiave = chiave(email);
        // contiamo solo gli account che esistono davvero, sennò qualcuno con tante email inventate
        // farebbe crescere la mappa all'infinito e riempirebbe la memoria del server (su Render sono 512 MB)
        if (!utenteRepository.existsByEmail(chiave)) {
            return;
        }
        Instant adesso = Instant.now();
        // compute legge il valore che c'è e lo sostituisce con quello nuovo tutto in un colpo,
        // anche se arrivano due richieste insieme. c è il conteggio di prima (null se non c'era).
        // la parte (k, c) -> { ... } è una lambda, cioè una piccola funzione scritta al volo
        conteggi.compute(chiave, (k, c) -> {
            if (c == null || scaduto(c, adesso)) {
                return new Conteggio(1, adesso, null);   // primo errore, oppure i vecchi sono scaduti: si riparte da 1
            }
            int errori = c.errori() + 1;
            // al quinto errore scatta il blocco di 15 minuti (il ? : è un if/else scritto su una riga)
            Instant blocco = errori >= MAX_ERRORI ? adesso.plus(FINESTRA) : null;
            return new Conteggio(errori, c.primoErrore(), blocco);
        });
    }

    // va chiamato quando la password è giusta, gli errori di prima non contano più
    public void riuscito(String email) {
        conteggi.remove(chiave(email));
    }

    // un conteggio è scaduto quando il blocco è finito oppure, se non c'era un blocco,
    // quando sono passati 15 minuti dal primo errore
    private boolean scaduto(Conteggio c, Instant adesso) {
        Instant fine = c.bloccatoFino() != null ? c.bloccatoFino() : c.primoErrore().plus(FINESTRA);
        return adesso.isAfter(fine);
    }

    // mettiamo l'email nella stessa forma che ha nel database: minuscola e senza spazi.
    // Locale.ROOT usa regole neutre, perché in alcune lingue (tipo il turco) toLowerCase trasforma la I in un altro modo
    private String chiave(String email) {
        return email.trim().toLowerCase(Locale.ROOT);
    }
}
