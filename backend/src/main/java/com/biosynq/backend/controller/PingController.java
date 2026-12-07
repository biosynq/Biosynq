package com.biosynq.backend.controller;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

// La "sveglia" per Render: il piano gratuito spegne il server dopo 15 minuti senza richieste.
// cron-job.org chiamerà GET /api/ping ogni 10 minuti, così il server resta acceso.
// Risponde soltanto "ok": NON legge e NON salva niente nel database (niente dati finti, D3).
// È aperto a tutti senza login (regola in SicurezzaConfig).
@RestController
public class PingController {

    @GetMapping("/api/ping")
    public String ping() {
        return "ok";
    }
}
