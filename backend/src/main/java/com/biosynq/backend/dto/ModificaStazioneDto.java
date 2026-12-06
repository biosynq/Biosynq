package com.biosynq.backend.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;

// Il JSON che React manda per MODIFICARE una stazione (PUT /api/v1/stazioni/{id}):
//   { "nome": "Oliveto nord", "idCampo": 2, "idColture": [1, 4] }
// idColture = gli id delle colture spuntate (tabella colture). È una lista perché sono più di una (N:M).
// La posizione (latitudine/longitudine) non c'è: si sceglierà cliccando sulla mappa (vedi 02, D7).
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
        List<Long> idColture
) {}
