package com.biosynq.backend.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

// Quello che manda la pagina "Nuova password", quella che si apre dal link dell'email
// quando uno ha dimenticato la password. Arriva un JSON { "codice": "xxx...", "password": "xxx" }
public record NuovaPasswordDto(
        // il codice del link, serve per capire di chi è la richiesta (come in CodiceDto)
        @NotBlank(message = "manca il codice")
        String codice,

        // la password nuova: non vuota e tra 8 e 72 caratteri,
        // le stesse regole che ci sono nella registrazione (RegistrazioneDto)
        @NotBlank(message = "la password è obbligatoria")
        @Size(min = 8, max = 72, message = "la password deve avere tra 8 e 72 caratteri")
        String password
) {}
