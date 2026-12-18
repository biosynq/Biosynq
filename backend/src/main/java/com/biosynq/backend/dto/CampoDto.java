package com.biosynq.backend.dto;

import java.util.List;

// Il JSON di UN campo che mandiamo al sito:
//   { "idCampo": 1, "nomeCampo": "Uliveto nord", "numeroStazioni": 3,
//     "perimetro": [ { "lat": 41.12, "lng": 16.87 }, ... ] }
// numeroStazioni non è una colonna della tabella campi: lo contiamo nel service.
// Serve al sito per dire "3 stazioni" e per spegnere "Elimina" quando il campo non è vuoto.
// perimetro = gli angoli del contorno, oppure null se il campo non è ancora stato disegnato.
// Niente id_utente (il sito non ne ha bisogno).
public record CampoDto(
        Long idCampo,
        String nomeCampo,
        long numeroStazioni,
        List<PerimetroDto.Punto> perimetro
) {}
