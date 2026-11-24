package com.biosynq.backend.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

// Il JSON che React manda per registrarsi:
//   { "nomeUtente": "Mario", "email": "mario@esempio.it", "password": "segreta123" }
// Le annotazioni sono i controlli: se uno non è rispettato Spring risponde da solo 400
// (Bad Request) e il nostro codice non parte nemmeno (serve @Valid nel controller).
public record RegistrazioneDto(

        @NotBlank(message = "il nome è obbligatorio")             // né null né vuoto né solo spazi
        @Size(max = 50, message = "il nome può avere al massimo 50 caratteri")
        String nomeUtente,

        @NotBlank(message = "l'email è obbligatoria")
        @Email(message = "l'email non è valida")                  // deve avere la forma nome@dominio
        String email,

        @NotBlank(message = "la password è obbligatoria")
        // Minimo 8 caratteri. Massimo 72 perché BCrypt ignora tutto ciò che viene dopo il 72° byte.
        @Size(min = 8, max = 72, message = "la password deve avere tra 8 e 72 caratteri")
        String password
) {}
