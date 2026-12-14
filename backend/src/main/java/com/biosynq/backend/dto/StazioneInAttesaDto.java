package com.biosynq.backend.dto;

import java.time.OffsetDateTime;

// Il JSON di UNA stazione IN_ATTESA, cioè registrata dall'ESP32 ma non ancora attivata dall'utente.
// GET /api/v1/stazioni/in-attesa restituisce una lista di questi: la pagina "Aggiungi stazione"
// la chiede ogni pochi secondi (polling) e, appena la lista non è vuota, mostra "Stazione accoppiata".
// Contiene solo ciò che serve a RICONOSCERE la scheda: niente token_hash, niente dati segreti.
public record StazioneInAttesaDto(
        Long idStazione,               // serve poi al POST /api/v1/stazioni/{id}/attiva
        String mac,                    // es. "AA:BB:CC:DD:EE:FF": le ultime 4 cifre sono nel nome del Wi-Fi
                                       // del portale ("Stazione_Meteo_EEFF"), così l'utente riconosce la sua scheda
        String firmwareVersion,        // es. "1.0.0"; null se la stazione non l'ha mandato
        OffsetDateTime ultimoContatto, // ultimo heartbeat ricevuto: "si è fatta sentire alle 10:32"
        Integer ultimoRssi             // potenza del segnale Wi-Fi nel campo (dBm, es. -60): utile già in fase di posa
) {
}
