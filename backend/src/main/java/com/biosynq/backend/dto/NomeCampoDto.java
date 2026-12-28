package com.biosynq.backend.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

// Quello che il sito manda quando l'utente crea un campo nuovo o cambia nome a un campo,
// tipo { "nomeCampo": "Uliveto nord" }.
// Usiamo lo stesso record per tutte e due le cose, tanto in entrambi i casi arriva solo il nome.
// Se uno dei controlli qui sotto non va bene, Spring risponde da solo con errore 400 (richiesta sbagliata).
// Però funziona solo se nel controller c'è @Valid davanti al parametro, sennò i controlli vengono saltati
public record NomeCampoDto(

        // il nome non può essere vuoto
        @NotBlank(message = "il nome del campo è obbligatorio")
        // Size controlla la lunghezza del testo: qui al massimo 50 caratteri
        @Size(max = 50, message = "il nome del campo può avere al massimo 50 caratteri")
        String nomeCampo
) {}
