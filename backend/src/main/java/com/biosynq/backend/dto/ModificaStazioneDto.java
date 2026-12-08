package com.biosynq.backend.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;

// Il JSON che React manda per MODIFICARE una stazione (PUT /api/v1/stazioni/{id}):
//   { "nome": "Oliveto nord", "idCampo": 2, "idColture": [1, 4], "latitudine": 41.11, "longitudine": 16.87 }
// idColture = gli id delle colture spuntate (tabella colture). È una lista perché sono più di una (N:M).
// latitudine/longitudine = il punto cliccato sulla mappa (FE-4); null = posizione non ancora scelta.
// Se un controllo non è rispettato Spring risponde da solo 400 (serve @Valid nel controller).
public record ModificaStazioneDto(

        @NotBlank(message = "il nome della stazione è obbligatorio")
        @Size(max = 50, message = "il nome della stazione può avere al massimo 50 caratteri")
        String nome,

        // @NotNull e non @NotBlank: @NotBlank vale solo per i testi, qui c'è un numero.
        @NotNull(message = "il campo è obbligatorio")
        Long idCampo,

        // @NotEmpty = la lista deve esserci e contenere almeno un elemento (almeno una coltura).
        @NotEmpty(message = "scegli almeno una coltura")
        List<Long> idColture,

        // Facoltative (niente @NotNull). Se ci sono, devono essere coordinate vere:
        // la latitudine va da -90 (Polo Sud) a 90 (Polo Nord), la longitudine da -180 a 180.
        // @DecimalMin/@DecimalMax ignorano i null: il controllo scatta solo se il valore c'è.
        @DecimalMin(value = "-90", message = "latitudine non valida")
        @DecimalMax(value = "90", message = "latitudine non valida")
        Double latitudine,

        @DecimalMin(value = "-180", message = "longitudine non valida")
        @DecimalMax(value = "180", message = "longitudine non valida")
        Double longitudine
) {}
