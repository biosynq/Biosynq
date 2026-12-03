package com.biosynq.backend.dto;

// Il JSON di UN campo che mandiamo al sito:
//   { "idCampo": 1, "nomeCampo": "Uliveto nord", "numeroStazioni": 3 }
// numeroStazioni non è una colonna della tabella campi: lo contiamo nel service.
// Serve al sito per dire "3 stazioni" e per spegnere "Elimina" quando il campo non è vuoto.
// Niente id_utente (il sito non ne ha bisogno) e niente perimetro (arriverà con la mappa, se lo faremo).
public record CampoDto(
        Long idCampo,
        String nomeCampo,
        long numeroStazioni
) {}
