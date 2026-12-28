package com.biosynq.backend.dto;

import java.util.List;

// Il JSON della pagina di UNA stazione (GET /api/v1/stazioni/{id}).
// Invece di riscrivere tutti i campi della carta, la carta la mettiamo dentro così com'è
// e aggiungiamo solo ciò che serve in più. Nel JSON diventa:
//   { "carta": { "nome": "...", "stato": "...", "ultimaMisura": {...} },
//     "colture": [ { "coltura": {...}, "stato": "VERDE", "causa": null }, ... ] }
public record DettaglioStazioneDto(
        CartaStazioneDto carta,          // gli stessi dati della carta della Home
        List<StatoColturaDto> colture,   // le colture una per una, con soglie e colore
        String firmwareVersion           // versione del programma sulla stazione (scheda tecnica); null = non nota
) {
}
