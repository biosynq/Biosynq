package com.biosynq.backend.dto;

import java.time.OffsetDateTime;

// Stazione registrata dall'ESP32 ma non ancora attivata dall'utente (GET /api/v1/stazioni/in-attesa).
// Contiene solo i dati utili a riconoscere la scheda nella pagina "Aggiungi stazione", senza token_hash.
public record StazioneInAttesaDto(
        Long idStazione,
        String mac,                    // le ultime 4 cifre compaiono nel nome del Wi-Fi del portale (Stazione_Meteo_EEFF)
        String firmwareVersion,        // null se non comunicata dalla stazione
        OffsetDateTime ultimoContatto,
        Integer ultimoRssi             // segnale Wi-Fi in dBm
) {
}
