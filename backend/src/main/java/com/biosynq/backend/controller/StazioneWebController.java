package com.biosynq.backend.controller;

import com.biosynq.backend.dto.CartaStazioneDto;
import com.biosynq.backend.service.StazioneWebService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.security.Principal;
import java.util.List;

// Indirizzi delle stazioni usati dal SITO (React). Quelli dell'ESP32 sono in StazioneController (Gabri).
// Tutti sotto /api/** → serve il login (vedi SicurezzaConfig).
@RestController
public class StazioneWebController {

    private final StazioneWebService stazioneWebService;

    public StazioneWebController(StazioneWebService stazioneWebService) {
        this.stazioneWebService = stazioneWebService;
    }

    // GET /api/v1/stazioni → le carte della Home dell'utente loggato.
    // L'utente lo ricaviamo dal Principal (cioè dal cookie), mai da un parametro mandato dal browser:
    // così nessuno può chiedere le stazioni di un altro.
    @GetMapping("/api/v1/stazioni")
    public List<CartaStazioneDto> carte(Principal principal) {
        return stazioneWebService.carteDellUtente(principal.getName());
    }
}
