package com.biosynq.backend.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.AllArgsConstructor;
import lombok.Data;

// Risposta inviata all'ESP32 quando la registrazione va a buon fine.
// Esempio: {"id_stazione": 7, "token": "32 caratteri casuali"}
@Data
@AllArgsConstructor
public class RispostaRegistrazioneDto {

    // La stazione lo ripete in ogni heartbeat e invio dati
    @JsonProperty("id_stazione")
    private Long idStazione;

    // Token in chiaro: viene inviato solo qui, nel database resta soltanto l'hash
    private String token;
}
