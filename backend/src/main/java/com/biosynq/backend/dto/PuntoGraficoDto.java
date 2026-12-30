package com.biosynq.backend.dto;

import java.time.OffsetDateTime;

// Un punto dei grafici dello storico (GET /api/v1/stazioni/{id}/misure?periodo=...).
// La forma è sempre la stessa per tutti i periodi, così il frontend disegna sempre allo stesso modo.
// Con 24 ore c'è un punto per ogni misura e orario è quando è arrivata.
// Con 7 o 30 giorni invece c'è un punto per giorno con le medie (come detto nel PDF, §3.9)
// e orario è la mezzanotte di quel giorno, ora italiana.
// Sono tutti Double, anche EC e NPK che nel database sono interi, perché le medie hanno la virgola.
// Un valore null vuol dire che non c'è: sensore guasto in quella misura o per tutto il giorno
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
        // con 24h è la pioggia di quell'invio, con 7 e 30 giorni è il totale del giorno
        // (qui si fa la somma, non la media)
        Double pioggiaMm,
        // quanto forte piove, in mm all'ora (mm/h), come fanno i servizi meteo.
        // con 24h è la pioggia dell'invio divisa per le ore passate da quello prima,
        // con 7 e 30 giorni è l'ora che ha piovuto di più nel giorno (il picco).
        // occhio che è una media sull'intervallo: un acquazzone di 10 minuti sembra più debole di quanto era
        Double pioggiaForzaMmOra,
        // solo per 7 e 30 giorni: quante misure (più o meno quante ore) hanno visto pioggia.
        // con 24h è null. Integer e non int proprio per poter essere null
        Integer orePioggia
) {
}
