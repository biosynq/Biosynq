package com.biosynq.backend.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;

// Il JSON con una sola email: { "email": "mario@esempio.it" }
// Serve a "Rimanda l'email" (e servirà a "Password dimenticata").
public record EmailDto(
        @NotBlank(message = "l'email è obbligatoria")
        @Email(message = "email non valida")
        String email
) {}
