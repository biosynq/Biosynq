package com.biosynq.backend.dto;

import java.time.OffsetDateTime;

// Serve per la targhetta Online / Offline nella pagina della stazione.
// Il backend la manda al sito così: { "online": true, "ultimoContatto": "2026-12-20T14:30:05Z" }
// (la calcola StazioneWebService.connessione)
public record ConnessioneDto(
        // true se la stazione si è fatta sentire da poco, false se è sparita
        boolean online,
        // data e ora dell'ultima volta che la stazione ha contattato il server.
        // OffsetDateTime è una data con l'ora e anche il fuso orario (il +01:00 dell'Italia).
        // resta null se la stazione non ha mai mandato niente
        OffsetDateTime ultimoContatto
) {}
