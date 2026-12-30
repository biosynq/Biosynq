package com.biosynq.backend.dto;

import jakarta.validation.constraints.NotBlank;

// L'utente clicca il link che gli abbiamo mandato, la pagina /conferma prende il codice
// dall'indirizzo e lo manda al backend come JSON { "codice": "xxx..." }.
// Spring lo trasforma in questo oggetto e lo passa ad AuthController.conferma

public record CodiceDto(
        // controllo sulla riga sotto: NotBlank vuol dire "non può essere vuoto" (blank = vuoto).
        // se il codice arriva "" o solo spazi o non arriva proprio, il backend si ferma subito
        // e risponde con l'errore scritto in message
        @NotBlank(message = "manca il codice")
        // l'unica cosa dentro il record: il codice, un testo tipo "xxx..."
        String codice
) {}
