package com.biosynq.backend.controller;

import com.biosynq.backend.entity.Suggerimento;
import com.biosynq.backend.service.SuggerimentoService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

import java.security.Principal;
import java.util.List;

// Indirizzi HTTP per leggere e richiedere i consigli dell'AI (tabella "suggerimenti").
// Tutti sotto /api/** -> richiedono il login (vedi SicurezzaConfig).
@RestController
public class SuggerimentoController {

    private final SuggerimentoService suggerimentoService;

    // Iniezione delle dipendenze tramite costruttore: Spring ci passa SuggerimentoService.
    public SuggerimentoController(SuggerimentoService suggerimentoService) {
        this.suggerimentoService = suggerimentoService;
    }

    // 1) GET /api/v1/stazioni/{id}/suggerimenti -> storico dei consigli AI della stazione {id}.
    //    Principal = l'utente loggato ricavato dal cookie JSESSIONID (principal.getName() è la sua email).
    @GetMapping("/api/v1/stazioni/{id}/suggerimenti")
    public List<Suggerimento> storico(@PathVariable Long id, Principal principal) {
        return suggerimentoService.storicoDellaStazione(principal.getName(), id);
    }

    // 2) POST /api/v1/stazioni/{id}/suggerimenti -> l'utente preme "Chiedi consiglio all'AI" (Requisito AI-2).
    @PostMapping("/api/v1/stazioni/{id}/suggerimenti")
    public Suggerimento analizzaManuale(@PathVariable Long id, Principal principal) {
        return suggerimentoService.richiediAnalisiManuale(principal.getName(), id);
    }
}
