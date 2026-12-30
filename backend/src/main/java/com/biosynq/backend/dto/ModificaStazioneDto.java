package com.biosynq.backend.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;

// Quello che il sito manda quando l'utente modifica una stazione (PUT /api/v1/stazioni/{id}):
//   { "nome": "Oliveto nord", "idCampo": 2, "idColture": [1, 4], "latitudine": 41.11, "longitudine": 16.87 }
// Se un controllo non va bene Spring risponde da solo con 400 (sempre se c'è @Valid nel controller)
public record ModificaStazioneDto(

        // il nome non vuoto e al massimo 50 caratteri
        @NotBlank(message = "il nome della stazione è obbligatorio")
        @Size(max = 50, message = "il nome della stazione può avere al massimo 50 caratteri")
        String nome,

        // qui NotNull e non NotBlank, perché NotBlank funziona solo con i testi e questo è un numero
        @NotNull(message = "il campo è obbligatorio")
        Long idCampo,

        // gli id delle colture spuntate. È una lista perché una stazione può avere più colture
        // (e una coltura sta in più stazioni, relazione N:M).
        // NotEmpty vuol dire che la lista deve esserci e avere almeno un elemento
        @NotEmpty(message = "scegli almeno una coltura")
        List<Long> idColture,

        // il punto cliccato sulla mappa. Sono facoltative (non c'è NotNull), null se la posizione
        // non è ancora stata scelta. Se ci sono però devono essere coordinate vere:
        // la latitudine va da -90 (Polo Sud) a 90 (Polo Nord), la longitudine da -180 a 180.
        // DecimalMin e DecimalMax lasciano passare i null, il controllo parte solo se il valore c'è
        @DecimalMin(value = "-90", message = "latitudine non valida")
        @DecimalMax(value = "90", message = "latitudine non valida")
        Double latitudine,

        @DecimalMin(value = "-180", message = "longitudine non valida")
        @DecimalMax(value = "180", message = "longitudine non valida")
        Double longitudine
) {}
