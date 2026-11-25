package com.biosynq.backend.dto;

import com.biosynq.backend.entity.Coltura;

// UNA coltura della stazione, vista nel dettaglio: le sue soglie + il suo colore calcolato sull'ultima misura.
// Serve per mostrare "coltura per coltura" (D4) e per disegnare i tachimetri (servono min e max).
// La Coltura si può mandare intera: contiene solo nome e soglie, niente di riservato (deciso il 19/11).
public record StatoColturaDto(
        Coltura coltura,     // nome + soglie (umidSuoloMin, umidSuoloMax, phMin, ...)
        String stato,        // VERDE / GIALLO / ROSSO / SCONOSCIUTO per QUESTA coltura
        String causa         // es. "Mandorlo: pH del suolo sopra il massimo (8.3, ideale 6–8)"; null se verde
) {
}
