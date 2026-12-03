package com.biosynq.backend.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

// Il JSON che React manda per CREARE o RINOMINARE un campo: { "nomeCampo": "Uliveto nord" }
// Un solo DTO per le due operazioni, perché in entrambe il sito manda solo il nome.
// Se un controllo non è rispettato Spring risponde da solo 400 (serve @Valid nel controller).
public record NomeCampoDto(

        @NotBlank(message = "il nome del campo è obbligatorio")
        @Size(max = 50, message = "il nome del campo può avere al massimo 50 caratteri")
        String nomeCampo
) {}
