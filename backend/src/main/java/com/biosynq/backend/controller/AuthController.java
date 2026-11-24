package com.biosynq.backend.controller;

import com.biosynq.backend.dto.ProfiloDto;
import com.biosynq.backend.dto.RegistrazioneDto;
import com.biosynq.backend.service.UtenteService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

// Indirizzi dell'autenticazione: registrazione, (poi) login, logout, "chi sono io".
@RestController
public class AuthController {

    private final UtenteService utenteService;

    public AuthController(UtenteService utenteService) {
        this.utenteService = utenteService;
    }

    // POST /api/v1/auth/registrazione  (aperto a tutti: vedi SicurezzaConfig)
    // @Valid = prima di entrare controlla le annotazioni di RegistrazioneDto (@NotBlank, @Email...).
    // @ResponseStatus(CREATED) = se va tutto bene risponde 201 "creato" invece del solito 200.
    @PostMapping("/api/v1/auth/registrazione")
    @ResponseStatus(HttpStatus.CREATED)
    public ProfiloDto registrazione(@Valid @RequestBody RegistrazioneDto dati) {
        return utenteService.registra(dati);
    }
}
