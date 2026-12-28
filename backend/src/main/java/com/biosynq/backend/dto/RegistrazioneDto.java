package com.biosynq.backend.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

// Quello che il sito manda quando uno si registra:
//   { "nomeUtente": "Mario", "email": "xxx@xxx.it", "password": "xxx" }
// Le annotazioni con la @ sono i controlli. Se uno non va bene Spring risponde da solo
// con 400 (Bad Request, cioè "richiesta sbagliata") e il nostro codice non parte proprio.
// Tutto questo però funziona solo se nel controller c'è @Valid
public record RegistrazioneDto(

        // il nome non può essere null, vuoto o fatto solo di spazi, e al massimo 50 caratteri
        @NotBlank(message = "il nome è obbligatorio")
        @Size(max = 50, message = "il nome può avere al massimo 50 caratteri")
        String nomeUtente,

        // non vuota e con la forma di un'email (nome@dominio)
        @NotBlank(message = "l'email è obbligatoria")
        @Email(message = "l'email non è valida")
        String email,

        @NotBlank(message = "la password è obbligatoria")
        // almeno 8 caratteri. Il massimo è 72 perché BCrypt (quello che trasforma la password
        // prima di salvarla) dopo il 72esimo byte non guarda più niente
        @Size(min = 8, max = 72, message = "la password deve avere tra 8 e 72 caratteri")
        String password
) {}
