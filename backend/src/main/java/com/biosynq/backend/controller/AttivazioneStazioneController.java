package com.biosynq.backend.controller;

import com.biosynq.backend.dto.DettaglioStazioneDto;
import com.biosynq.backend.dto.ModificaStazioneDto;
import com.biosynq.backend.dto.StazioneInAttesaDto;
import com.biosynq.backend.service.AttivazioneStazioneService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import java.security.Principal;
import java.util.List;

// Indirizzi usati dal sito per la procedura "Aggiungi stazione".
// Richiedono il login: senza una sessione valida Spring Security risponde 401.
@RestController
public class AttivazioneStazioneController {

    private final AttivazioneStazioneService attivazioneStazioneService;

    public AttivazioneStazioneController(AttivazioneStazioneService attivazioneStazioneService) {
        this.attivazioneStazioneService = attivazioneStazioneService;
    }

    // Stazioni dell'utente registrate ma non ancora attivate. Il sito lo richiama ogni pochi secondi.
    // Non va in conflitto con /api/v1/stazioni/{id}: Spring preferisce il percorso scritto per intero.
    // Principal è l'utente loggato: getName() restituisce la sua email.
    @GetMapping("/api/v1/stazioni/in-attesa")
    public List<StazioneInAttesaDto> inAttesa(Principal principal) {
        return attivazioneStazioneService.inAttesa(principal.getName());
    }

    // Attiva la stazione con nome, campo, colture e posizione scelti dall'utente.
    // @Valid controlla i dati prima di chiamare il service: se non sono validi la risposta è 400.
    // Altri errori: 403 limite del piano, 404 stazione non trovata, 409 stazione non in attesa.
    @PostMapping("/api/v1/stazioni/{id}/attiva")
    public DettaglioStazioneDto attiva(@PathVariable Long id, @Valid @RequestBody ModificaStazioneDto dati,
                                       Principal principal) {
        return attivazioneStazioneService.attiva(principal.getName(), id, dati);
    }
}
