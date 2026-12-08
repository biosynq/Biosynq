package com.biosynq.backend.dto;

import com.biosynq.backend.entity.Misura;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;

// Il JSON di UNA carta della Home (GET /api/v1/stazioni restituisce una lista di queste).
// Mette insieme pezzi presi da tabelle diverse: stazioni, campi, colture, misure.
// NON contiene i dati tecnici o segreti della stazione (token_hash, mac, intervalli...).
public record CartaStazioneDto(
        Long idStazione,
        String nome,                 // es. "Oliveto nord"
        Long idCampo,                // per il filtro per campo (D7)
        String nomeCampo,            // es. "Contrada Lamie"; null se la stazione non ha un campo
        List<String> colture,        // es. ["Olivo", "Mandorlo"]; per il filtro per coltura
        String stato,                // VERDE / GIALLO / ROSSO / SCONOSCIUTO (calcolato da StatoService)
        String causaStato,           // es. "Olivo: umidità del suolo sotto il minimo (12, ideale 15–35)"; null se verde
        boolean offline,             // true → carta grigia "offline da X ore" (D4)
        OffsetDateTime ultimoContatto, // per scrivere "offline da X ore" / "aggiornata alle 10:30"
        BigDecimal pioggia24hMm,     // mm di pioggia nelle ultime 24 ore (D10)
        boolean staPiovendo,         // l'ultimo invio aveva scatti > 0 (D10)
        Double latitudine,           // per il pallino sulla mappa (FE-4); null se la posizione non è ancora stata scelta
        Double longitudine,          // come sopra: null = stazione non mostrata sulla mappa
        Misura ultimaMisura         // tutti i valori dell'ultima misura; null se non ne ha ancora mandate
) {
}
