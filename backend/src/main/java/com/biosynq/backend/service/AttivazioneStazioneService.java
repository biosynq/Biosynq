package com.biosynq.backend.service;

import com.biosynq.backend.dto.StazioneInAttesaDto;
import com.biosynq.backend.entity.Stazione;
import com.biosynq.backend.entity.Utente;
import com.biosynq.backend.repository.StazioneRepository;
import com.biosynq.backend.repository.UtenteRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.util.ArrayList;
import java.util.List;

// Procedura "Aggiungi stazione" vista dal SITO: dopo che l'ESP32 si è registrato (StazioneService.registra),
// la stazione è IN_ATTESA; qui il sito la trova (inAttesa) e, più avanti, la attiva.
// Classe separata da StazioneWebService (di Francesco) per non modificare il suo file.
@Service
public class AttivazioneStazioneService {

    private final UtenteRepository utenteRepository;
    private final StazioneRepository stazioneRepository;

    // Iniezione delle dipendenze dal costruttore (come in StazioneService): Spring passa i repository all'avvio.
    public AttivazioneStazioneService(UtenteRepository utenteRepository, StazioneRepository stazioneRepository) {
        this.utenteRepository = utenteRepository;
        this.stazioneRepository = stazioneRepository;
    }

    // Le stazioni dell'utente loggato registrate dall'ESP32 ma non ancora attivate.
    // La pagina "Aggiungi stazione" la chiama ogni pochi secondi (polling): lista vuota = "ancora niente, aspetta".
    // L'email arriva dal controller, che la prende dal cookie di sessione (mai dal browser: non sarebbe affidabile).
    public List<StazioneInAttesaDto> inAttesa(String email) {

        // 1) Dall'email all'utente. Se non esiste (caso quasi impossibile: è loggato) → 404.
        Utente utente = utenteRepository.findByEmail(email)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "utente non trovato"));

        // 2) Solo le SUE stazioni IN_ATTESA, dalla più vecchia alla più nuova.
        //    SELECT * FROM stazioni WHERE id_utente = ? AND stato_registrazione = 'IN_ATTESA' ORDER BY id_stazione
        //    Query già esistente (la usa la Home con "ATTIVA"): filtrando per id_utente, nessuno vede le stazioni altrui.
        List<Stazione> stazioni = stazioneRepository
                .findByIdUtenteAndStatoRegistrazioneOrderByIdStazione(utente.getIdUtente(), "IN_ATTESA");

        // 3) Ogni entity Stazione → un DTO con i soli campi da mostrare (niente token_hash).
        //    I valori vanno nello STESSO ordine dei campi del record StazioneInAttesaDto.
        List<StazioneInAttesaDto> risultato = new ArrayList<>();
        for (Stazione stazione : stazioni) {
            risultato.add(new StazioneInAttesaDto(
                    stazione.getIdStazione(),
                    stazione.getMac(),
                    stazione.getFirmwareVersion(),
                    stazione.getUltimoContatto(),
                    stazione.getUltimoRssi()
            ));
        }
        return risultato;   // nessuna stazione → lista vuota [], mai null
    }
}
