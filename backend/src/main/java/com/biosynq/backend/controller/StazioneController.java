package com.biosynq.backend.controller;

import com.biosynq.backend.dto.RichiestaStazioneDto;
import com.biosynq.backend.service.StazioneService;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

// Unica "porta d'ingresso" delle stazioni ESP32: tutti i pacchetti arrivano a POST /api/v1/station.
// Il controller NON decide nulla: guarda il campo "tipo" e passa la richiesta al metodo giusto del service.
@RestController
public class StazioneController {

    private final StazioneService stazioneService;

    // Spring passa il service all'avvio (iniezione tramite costruttore, come negli altri controller).
    public StazioneController(StazioneService stazioneService) {
        this.stazioneService = stazioneService;
    }

    // @PostMapping: questo metodo risponde alle richieste POST su questo indirizzo.
    // @RequestBody: Jackson legge il JSON del corpo della richiesta e riempie un RichiestaStazioneDto.
    // Restituisce Object perché la risposta cambia in base al tipo
    // (RispostaRegistrazioneDto per la registrazione, RispostaComandiDto per heartbeat e dati):
    // qualunque oggetto sia, Spring lo trasforma in JSON.
    @PostMapping("/api/v1/station")
    public Object ricevi(@RequestBody RichiestaStazioneDto richiesta) {

        // Uno switch su una String null lancia NullPointerException (errore 500):
        // controlliamo prima e rispondiamo con un 400 chiaro.
        if (richiesta.getTipo() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "campo tipo mancante");
        }

        // Smistamento in base al tipo di pacchetto.
        // Forma "a freccia" (case X -> ...): nessun break, nessun rischio di "cadere" nel case successivo.
        switch (richiesta.getTipo()) {
            case "registrazione" -> {
                return stazioneService.registra(richiesta);
            }
            case "heartbeat", "dati" -> {
                // Passi 10-12: verifica del token, heartbeat, salvataggio misure. Non ancora implementati.
                throw new ResponseStatusException(HttpStatus.NOT_IMPLEMENTED, "tipo non ancora gestito");
            }
            default -> {
                // Qualunque altro valore (es. "ciao") non fa parte del protocollo.
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "tipo sconosciuto: " + richiesta.getTipo());
            }
        }
    }
}
