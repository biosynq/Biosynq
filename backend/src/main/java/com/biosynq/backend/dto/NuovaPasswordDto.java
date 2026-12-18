package com.biosynq.backend.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

// Il JSON che manda la pagina "Nuova password" (aperta dal link dell'email):
//   { "codice": "kQ8x...", "password": "nuovaSegreta123" }
// Stesse regole della password della registrazione (RegistrazioneDto): 8–72 caratteri.
public record NuovaPasswordDto(
        @NotBlank(message = "manca il codice")
        String codice,

        @NotBlank(message = "la password è obbligatoria")
        @Size(min = 8, max = 72, message = "la password deve avere tra 8 e 72 caratteri")
        String password
) {}
