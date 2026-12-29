package com.biosynq.backend.controller;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

// Serve a tenere sveglio il server su Render. Col piano gratuito, se per 15 minuti
// non arriva nessuna richiesta, Render spegne il server.
// Allora cron-job.org chiama GET /api/ping ogni 10 minuti e il server resta acceso.
// Risponde solo "ok", non legge e non salva niente nel database.
// Si può chiamare senza login, la regola sta in SicurezzaConfig
@RestController
public class PingController {

    // GetMapping collega l'indirizzo GET /api/ping a questo metodo:
    // quando arriva quella richiesta Spring chiama ping() e manda indietro quello che restituisce
    @GetMapping("/api/ping")
    public String ping() {
        return "ok";
    }
}
