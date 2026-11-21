package com.biosynq.backend.service;

import com.biosynq.backend.dto.RichiestaStazioneDto;
import com.biosynq.backend.dto.RispostaRegistrazioneDto;
import com.biosynq.backend.entity.Stazione;
import com.biosynq.backend.entity.Utente;
import com.biosynq.backend.repository.StazioneRepository;
import com.biosynq.backend.repository.UtenteRepository;
import com.biosynq.backend.util.TokenUtil;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;  // Eccezione che Spring trasforma direttamente in una risposta HTTP con quel codice.

import java.util.Optional;

// Logica dei pacchetti che arrivano dalle stazioni ESP32 (registrazione, heartbeat, dati).
// Il controller riceverà il JSON e passerà qui il DTO: tutte le decisioni
// (chi è la stazione, il token è giusto?, cosa rispondere) si prendono in questa classe.
@Service
public class StazioneService {

    // Tabella "stazioni": cercare una stazione per MAC, crearla, aggiornarla.
    private final StazioneRepository stazioneRepository;

    // Tabella "utenti": capire a quale utente appartiene la stazione tramite l'api_key.
    private final UtenteRepository utenteRepository;

    // Iniezione delle dipendenze tramite costruttore: all'avvio Spring crea
    // i due repository e li passa qui. Noi non scriviamo mai "new StazioneService(...)".
    public StazioneService(StazioneRepository stazioneRepository,
                           UtenteRepository utenteRepository) {
        this.stazioneRepository = stazioneRepository;
        this.utenteRepository = utenteRepository;
    }

    // Gestisce il pacchetto "registrazione" dell'ESP32.
    // Restituisce id + token da rimandare alla stazione, oppure lancia un errore HTTP.
    public RispostaRegistrazioneDto registra(RichiestaStazioneDto richiesta) {

        // 1) Controllo dei campi obbligatori: senza MAC o senza api_key non possiamo fare nulla.
        //    400 Bad Request = "il pacchetto che mi hai mandato è incompleto".
        if (richiesta.getMac() == null || richiesta.getApiKey() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "mac e api_key sono obbligatori");
        }

        // Il DB accetta solo MAC in maiuscolo (CHECK con regex): lo normalizziamo qui,
        // così "aa:bb:..." e "AA:BB:..." sono riconosciuti come la stessa scheda.
        String mac = richiesta.getMac().toUpperCase();

        //l'Optional genera una scatola vuote che se non riempita permette di lanciare un eccezzione
        // 2) A quale utente appartiene la stazione? Lo dice l'api_key.
        Optional<Utente> utenteTrovato = utenteRepository.findByChiaveUtenteStazioni(richiesta.getApiKey());
        if (utenteTrovato.isEmpty()) {
            // Nessun utente con quella chiave: chiave sbagliata → 403 Forbidden.
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "api_key non valida");
        }
        Utente utente = utenteTrovato.get();  // Qui siamo sicuri che c'è: l'if sopra ha già escluso il caso vuoto.

        // 3) La scheda si era già registrata in passato? Si cerca per MAC.
        Optional<Stazione> stazioneTrovata = stazioneRepository.findByMac(mac);
        Stazione stazione;
        if (stazioneTrovata.isPresent()) {
            // Sì: riusiamo la stessa riga, quindi lo STESSO id_stazione (regola del protocollo).
            stazione = stazioneTrovata.get();
        } else {
            // No: prima registrazione di questa scheda → nuova riga.
            // stato_registrazione parte da IN_ATTESA e gli intervalli da 1 h / 60 s (default dell'entity).
            stazione = new Stazione();
            stazione.setMac(mac);
            stazione.setIdUtente(utente.getIdUtente());
        }

        // Valori che la stazione ci comunica a ogni registrazione: li aggiorniamo sempre
        // (es. dopo un aggiornamento del firmware la versione cambia).
        stazione.setFirmwareVersion(richiesta.getFirmwareVersion());
        if (richiesta.getMmPerScatto() != null) {
            // Se la stazione non lo manda teniamo il valore già presente (o il default 0.2794).
            stazione.setMmPerScatto(richiesta.getMmPerScatto());
        }

        // 4) Token nuovo a ogni registrazione: quello vecchio smette di valere
        //    perché nel DB sovrascriviamo il suo hash.
        String token = TokenUtil.generaToken();          // Token in chiaro: va SOLO alla stazione.
        stazione.setTokenHash(TokenUtil.hash(token));    // Nel DB salviamo solo l'impronta SHA-256.

        // 5) Salvataggio: INSERT se la stazione è nuova, UPDATE se esisteva già.
        //    save() restituisce la stazione salvata, con l'id generato dal DB.
        Stazione salvata = stazioneRepository.save(stazione);

        // 6) Risposta per l'ESP32: {"id_stazione": N, "token": "..."}
        return new RispostaRegistrazioneDto(salvata.getIdStazione(), token);
    }
}
