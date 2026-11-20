package com.biosynq.backend.dto;

import com.fasterxml.jackson.annotation.JsonProperty;  // Permette di dire "questo campo Java corrisponde a questa chiave del JSON".
import lombok.Data;                                     // Genera getter e setter: Jackson li usa per riempire l'oggetto.

import java.math.BigDecimal;                            // Numero decimale preciso, come nella colonna mm_per_scatto della tabella stazioni.

// Il "modulo" in cui Spring copia il JSON che l'ESP32 manda a POST /api/v1/station.
// L'ESP32 usa UN SOLO indirizzo per tutti i pacchetti (registrazione, heartbeat, dati),
// quindi questa classe contiene i campi di tutti e tre: quelli che in un pacchetto
// non ci sono restano semplicemente null.
// Per ora ci sono solo i campi comuni e quelli della registrazione.
@Data
public class RichiestaStazioneDto {

    // ===== Campi presenti in TUTTI i pacchetti =====

    // "registrazione", "heartbeat" o "dati": dice al server come trattare il pacchetto.
    private String tipo;

    // MAC della scheda, es. "B2:A1:33:44:55:66". Non cambia mai: identifica la scheda fisica.
    private String mac;

    // Versione del firmware. Nel JSON si chiama "fw", in Java usiamo un nome più chiaro.
    @JsonProperty("fw")
    private String firmwareVersion;

    // Secondi dall'ultima accensione: se scende rispetto al pacchetto prima, la stazione si è riavviata.
    @JsonProperty("uptime_s")
    private Long uptimeS;

    // Ora della stazione in secondi Unix. Può mancare (se la stazione non ha sincronizzato l'orologio):
    // per questo è Long e non long, così può valere null.
    private Long ts;

    // Potenza del segnale Wi-Fi in dBm (es. -33 ottimo, sotto -80 scarso).
    private Integer rssi;

    // ===== Campi presenti SOLO nella registrazione =====

    // La chiave dell'utente inserita nel portale della stazione (= utenti.chiave_utente_stazioni).
    @JsonProperty("api_key")
    private String apiKey;

    // Taratura del pluviometro: quanti mm di pioggia vale ogni scatto (0.2794 di fabbrica).
    @JsonProperty("mm_per_scatto")
    private BigDecimal mmPerScatto;
}
