package com.biosynq.backend.controller;

import com.biosynq.backend.dto.StazioneInAttesaDto;
import com.biosynq.backend.service.AttivazioneStazioneService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.security.Principal;
import java.util.List;

// Indirizzi del SITO per la procedura "Aggiungi stazione" (trovare e attivare una stazione appena registrata).
// Sotto /api/** → serve il login (SicurezzaConfig di Francesco): senza cookie di sessione Spring risponde 401
// e questo metodo non viene nemmeno chiamato.
// Il controller smista e basta: la logica sta in AttivazioneStazioneService (come per StazioneController).
@RestController
public class AttivazioneStazioneController {

    private final AttivazioneStazioneService attivazioneStazioneService;

    // Spring passa il service all'avvio (iniezione dal costruttore).
    public AttivazioneStazioneController(AttivazioneStazioneService attivazioneStazioneService) {
        this.attivazioneStazioneService = attivazioneStazioneService;
    }

    // GET /api/v1/stazioni/in-attesa → le stazioni dell'utente registrate dall'ESP32 ma non ancora attivate.
    // La pagina "Aggiungi stazione" lo chiama ogni pochi secondi (polling): [] = non è arrivata ancora nessuna.
    // Non va in conflitto con GET /api/v1/stazioni/{id} (Francesco): Spring preferisce sempre il percorso
    // scritto per intero ("in-attesa") a quello con il "buco" {id}.
    // Principal = l'utente loggato ricavato dal cookie: getName() restituisce la sua email.
    @GetMapping("/api/v1/stazioni/in-attesa")
    public List<StazioneInAttesaDto> inAttesa(Principal principal) {
        return attivazioneStazioneService.inAttesa(principal.getName());
    }
}
