package com.biosynq.backend.dto;

import com.fasterxml.jackson.annotation.JsonProperty;  // Per scegliere il nome della chiave nel JSON di uscita.
import lombok.AllArgsConstructor;                       // Genera un costruttore che riceve tutti i campi.
import lombok.Data;                                     // Genera i getter: Jackson li usa per LEGGERE l'oggetto e scrivere il JSON.

// La risposta che il server manda all'ESP32 quando la registrazione è andata a buon fine.
// Jackson la trasforma in: {"id_stazione": 7, "token": "32 caratteri casuali"}
// L'ESP32 salva questi due valori in memoria e li userà in ogni heartbeat e invio dati.
@Data
@AllArgsConstructor
public class RispostaRegistrazioneDto {

    // L'ID della stazione nel database (deve essere > 0, altrimenti il firmware scarta la risposta).
    @JsonProperty("id_stazione")
    private Long idStazione;

    // Il token IN CHIARO: è l'unica volta che esce dal server.
    // Nel database salviamo solo il suo hash, quindi poi nemmeno noi potremo più rileggerlo.
    private String token;
}
