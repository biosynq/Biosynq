package com.biosynq.backend.controller;

import com.biosynq.backend.dto.RichiestaStazioneDto;
import com.biosynq.backend.dto.RispostaComandiDto;
import com.biosynq.backend.service.FirmwareService;
import com.biosynq.backend.service.StazioneService;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;  // "Busta" della risposta HTTP: codice di stato + corpo (+ intestazioni).
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

// Unica "porta d'ingresso" delle stazioni ESP32: tutti i pacchetti arrivano a POST /api/v1/station.
// Il controller NON decide nulla: guarda il campo "tipo" e passa la richiesta al metodo giusto del service.
@RestController
public class StazioneController {

    private final StazioneService stazioneService;

    // Il file del firmware da distribuire a distanza.
    private final FirmwareService firmwareService;

    // Spring passa il service all'avvio (iniezione tramite costruttore, come negli altri controller).
    public StazioneController(StazioneService stazioneService, FirmwareService firmwareService) {
        this.stazioneService = stazioneService;
        this.firmwareService = firmwareService;
    }

    // @PostMapping: questo metodo risponde alle richieste POST su questo indirizzo.
    // @RequestBody: Jackson legge il JSON del corpo della richiesta e riempie un RichiestaStazioneDto.
    // Restituisce ResponseEntity perché per l'heartbeat dobbiamo scegliere ANCHE il codice HTTP
    // (200 se tutto ok, 401 se la stazione non è riconosciuta), non solo il corpo.
    // <Object>: il corpo cambia in base al tipo (RispostaRegistrazioneDto o RispostaComandiDto);
    // qualunque oggetto sia, Spring lo trasforma in JSON.
    @PostMapping("/api/v1/station")
    public ResponseEntity<Object> ricevi(@RequestBody RichiestaStazioneDto richiesta) {

        // Uno switch su una String null lancia NullPointerException (errore 500):
        // controlliamo prima e rispondiamo con un 400 chiaro.
        if (richiesta.getTipo() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "campo tipo mancante");
        }

        // Smistamento in base al tipo di pacchetto.
        // Forma "a freccia" (case X -> ...): nessun break, nessun rischio di "cadere" nel case successivo.
        switch (richiesta.getTipo()) {
            case "registrazione" -> {
                // ok(...) = codice 200 + l'oggetto come corpo JSON.
                return ResponseEntity.ok(stazioneService.registra(richiesta));
            }
            case "heartbeat" -> {
                return rispostaComandi(stazioneService.heartbeat(richiesta));
            }
            case "dati" -> {
                return rispostaComandi(stazioneService.dati(richiesta));
            }
            case "firmware" -> {
                // La stazione scarica l'aggiornamento. Prima si controlla che sia una delle nostre (id + mac + token).
                if (!stazioneService.riconosciuta(richiesta)) {
                    throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "stazione non riconosciuta");
                }
                // Qui la risposta non è JSON ma il file così com'è: "octet-stream" = byte qualsiasi.
                return ResponseEntity.ok()
                        .contentType(MediaType.APPLICATION_OCTET_STREAM)
                        .body(firmwareService.file(richiesta.getIdStazione()));   // 404 se per lei non c'è nulla
            }
            default -> {
                // Qualunque altro valore (es. "ciao") non fa parte del protocollo.
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "tipo sconosciuto: " + richiesta.getTipo());
            }
        }
    }

    // Mette nella "busta" HTTP la risposta di heartbeat e dati, scegliendo il codice.
    // Il service ha già deciso COSA rispondere; qui scegliamo solo il codice HTTP.
    // Un solo metodo per i due pacchetti: la regola 200/401 è scritta una volta sola.
    private ResponseEntity<Object> rispostaComandi(RispostaComandiDto risposta) {
        // Boolean.TRUE.equals: il campo vale null quando la stazione è riconosciuta.
        if (Boolean.TRUE.equals(risposta.getRegistrazioneRichiesta())) {
            // 401 Unauthorized + {"registrazione_richiesta":true}: il firmware si ri-registra.
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(risposta);
        }
        // 200 OK + gli ordini per la stazione (attivo, intervalli, eventuale forza_lettura).
        return ResponseEntity.ok(risposta);
    }
}
