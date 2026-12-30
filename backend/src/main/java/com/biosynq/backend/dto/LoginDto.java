package com.biosynq.backend.dto;

import jakarta.validation.constraints.NotBlank;

// Quello che il sito manda quando l'utente fa il login, cioè un JSON
// { "email": "xxx@xxx.it", "password": "xxx" } che Spring trasforma in questo record.
// Qui controlliamo solo che i due campi non siano vuoti. Se la password è giusta o sbagliata
// non lo decide questo file, lo vede dopo il login vero e proprio (AuthController)
public record LoginDto(

        // l'email non può essere vuota, sennò errore con questo messaggio
        @NotBlank(message = "l'email è obbligatoria")
        String email,

        // stessa cosa per la password
        @NotBlank(message = "la password è obbligatoria")
        String password
) {}
