package com.biosynq.backend.dto;

import java.util.List;

// Tutto quello che serve alla pagina di una stazione (GET /api/v1/stazioni/{id}).
// La carta della Home ha già quasi tutti i dati, quindi invece di riscriverli
// la mettiamo dentro così com'è e ci aggiungiamo solo le cose in più.
// Nel JSON che arriva al sito viene fuori più o meno così:
//   { "carta": { "nome": "...", "stato": "...", "ultimaMisura": {...} },
//     "colture": [ { "coltura": {...}, "stato": "VERDE", "causa": null }, ... ],
//     "firmwareVersion": "..." }
public record DettaglioStazioneDto(
        // gli stessi dati della carta della Home (un record dentro un altro record)
        CartaStazioneDto carta,
        // List = una lista di elementi tutti dello stesso tipo, qui uno StatoColturaDto
        // per ogni coltura della stazione, ognuno con le sue soglie e il suo colore
        List<StatoColturaDto> colture,
        // la versione del programma che gira sulla stazione, la mostriamo nella scheda tecnica.
        // null se non la sappiamo
        String firmwareVersion
) {
}
