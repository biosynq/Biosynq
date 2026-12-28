package com.biosynq.backend.dto;

import java.util.List;

// Un campo, come lo mandiamo al sito. Nel JSON viene fuori così:
//   { "idCampo": 1, "nomeCampo": "Uliveto nord", "numeroStazioni": 3,
//     "perimetro": [ { "lat": 41.12, "lng": 16.87 }, ... ] }
// id_utente non c'è perché al sito non serve
public record CampoDto(
        Long idCampo,
        String nomeCampo,
        // quante stazioni ci sono nel campo. Non è una colonna della tabella campi,
        // lo contiamo noi nel service. Il sito lo usa per scrivere "3 stazioni"
        // e per spegnere il bottone Elimina se il campo non è vuoto
        long numeroStazioni,
        // gli angoli del contorno disegnato sulla mappa (Punto è il record dentro PerimetroDto).
        // null se il campo non è ancora stato disegnato
        List<PerimetroDto.Punto> perimetro
) {}
