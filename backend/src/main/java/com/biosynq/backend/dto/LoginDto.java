package com.biosynq.backend.dto;

import jakarta.validation.constraints.NotBlank;

// Il JSON che React manda per entrare:
//   { "email": "mario@esempio.it", "password": "segreta123" }
// Qui basta che i campi non siano vuoti: se la password è giusta lo decide il login, non @Valid.
public record LoginDto(

        @NotBlank(message = "l'email è obbligatoria")
        String email,

        @NotBlank(message = "la password è obbligatoria")
        String password
) {}
