package com.biosynq.backend.dto;

import java.time.OffsetDateTime;

// UN punto dei grafici dello storico (GET /api/v1/stazioni/{id}/misure?periodo=...).
// Stessa forma per tutti i periodi, così il frontend disegna sempre allo stesso modo:
//   - 24h      → un punto per ogni misura ricevuta, "orario" = quando è arrivata;
//   - 7g / 30g → un punto per giorno con le MEDIE (§3.9 del PDF), "orario" = mezzanotte (ora italiana) di quel giorno.
// Tutti Double (anche EC e NPK, che nel database sono interi) perché le medie hanno la virgola.
// null = nessun valore (sensore guasto in quella misura, o in tutto quel giorno).
public record PuntoGraficoDto(
        OffsetDateTime orario,
        Double temperaturaAria,
        Double umiditaAria,
        Double temperaturaSuolo,
        Double umiditaSuolo,
        Double ecSuolo,
        Double phSuolo,
        Double azoto,
        Double fosforo,
        Double potassio,
        Double pioggiaMm,     // 24h: pioggia di quell'invio; 7g/30g: TOTALE del giorno (somma, non media)
        // Forza della pioggia in mm all'ora (mm/h), la misura usata dai servizi meteo.
        // 24h: la pioggia di quell'invio divisa per le ore passate dall'invio precedente;
        // 7g/30g: la forza dell'ora più piovosa del giorno (il "picco").
        // È una MEDIA sull'intervallo: un acquazzone di 10 minuti risulta più debole di com'è stato.
        Double pioggiaForzaMmOra,
        Integer orePioggia    // solo 7g/30g: quante misure (≈ ore) hanno visto pioggia; 24h: null
) {
}
