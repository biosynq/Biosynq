package com.biosynq.backend.dto;

import jakarta.validation.constraints.NotBlank;

// Il JSON che React manda quando l'utente apre il link dell'email: { "codice": "kQ8x..." }
// (la pagina /conferma legge il codice dall'indirizzo e lo gira al backend).
public record CodiceDto(
        @NotBlank(message = "manca il codice")
        String codice
) {}
