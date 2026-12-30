package com.biosynq.backend.controller;

import com.biosynq.backend.dto.RichiestaStazioneDto;
import com.biosynq.backend.dto.RispostaComandiDto;
import com.biosynq.backend.service.FirmwareService;
import com.biosynq.backend.service.StazioneService;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

// Punto di ingresso delle stazioni ESP32: tutti i pacchetti arrivano a POST /api/v1/station.
// In base al campo "tipo" la richiesta passa al metodo giusto del service.
@RestController
public class StazioneController {

    private final StazioneService stazioneService;
    private final FirmwareService firmwareService;

    public StazioneController(StazioneService stazioneService, FirmwareService firmwareService) {
        this.stazioneService = stazioneService;
        this.firmwareService = firmwareService;
    }

    // ResponseEntity permette di scegliere anche il codice HTTP (200 o 401).
    // Il corpo è Object perché cambia con il tipo di pacchetto: JSON oppure il file del firmware.
    @PostMapping("/api/v1/station")
    public ResponseEntity<Object> ricevi(@RequestBody RichiestaStazioneDto richiesta) {

        // Uno switch su una stringa null darebbe errore 500: meglio un 400 chiaro
        if (richiesta.getTipo() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "campo tipo mancante");
        }

        switch (richiesta.getTipo()) {
            case "registrazione" -> {
                return ResponseEntity.ok(stazioneService.registra(richiesta));
            }
            case "heartbeat" -> {
                return rispostaComandi(stazioneService.heartbeat(richiesta));
            }
            case "dati" -> {
                return rispostaComandi(stazioneService.dati(richiesta));
            }
            case "firmware" -> {
                // Il file si può scaricare solo da una stazione riconosciuta (id, MAC e token)
                if (!stazioneService.riconosciuta(richiesta)) {
                    throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "stazione non riconosciuta");
                }
                // Qui la risposta non è JSON ma il contenuto binario del file
                return ResponseEntity.ok()
                        .contentType(MediaType.APPLICATION_OCTET_STREAM)
                        .body(firmwareService.file(richiesta.getIdStazione()));   // 404 se non c'è un aggiornamento per lei
            }
            default -> {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "tipo sconosciuto: " + richiesta.getTipo());
            }
        }
    }

    // Sceglie il codice HTTP per le risposte a heartbeat e dati
    private ResponseEntity<Object> rispostaComandi(RispostaComandiDto risposta) {
        // Il campo è null quando la stazione è riconosciuta, per questo si usa Boolean.TRUE.equals
        if (Boolean.TRUE.equals(risposta.getRegistrazioneRichiesta())) {
            // 401: il firmware si registra di nuovo
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(risposta);
        }
        // 200 con i comandi per la stazione
        return ResponseEntity.ok(risposta);
    }
}
