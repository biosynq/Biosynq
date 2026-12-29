package com.biosynq.backend.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Data;

import java.math.BigDecimal;

// Pacchetto JSON inviato dall'ESP32 a POST /api/v1/station.
// L'indirizzo è unico per tutti i tipi di pacchetto: i campi non previsti da quel tipo restano null.
@Data
public class RichiestaStazioneDto {

    // ===== Campi comuni a tutti i pacchetti =====

    // "registrazione", "heartbeat", "dati" o "firmware" (download di un aggiornamento)
    private String tipo;

    // Indirizzo MAC della scheda, es. "B2:A1:33:44:55:66"
    private String mac;

    @JsonProperty("fw")
    private String firmwareVersion;

    // Secondi dall'ultima accensione
    @JsonProperty("uptime_s")
    private Long uptimeS;

    // Ora della stazione in secondi Unix, null se l'orologio non è ancora sincronizzato
    private Long ts;

    // Potenza del segnale Wi-Fi in dBm
    private Integer rssi;

    // ===== Solo heartbeat: dati di diagnostica, scritti nel log del server =====

    // "corrente", "programmato", "watchdog", "errore", "tensione" o "altro"
    @JsonProperty("causa_riavvio")
    private String causaRiavvio;

    // Minimo di RAM libera dall'accensione, in byte: se cala di continuo indica una perdita di memoria
    @JsonProperty("memoria_minima")
    private Long memoriaMinima;

    // Misure salvate sulla stazione e non ancora consegnate
    @JsonProperty("misure_in_attesa")
    private Integer misureInAttesa;

    // ===== Solo registrazione =====

    // Chiave dell'utente inserita nel portale della stazione (utenti.chiave_utente_stazioni)
    @JsonProperty("api_key")
    private String apiKey;

    // Taratura del pluviometro: mm di pioggia per ogni scatto
    @JsonProperty("mm_per_scatto")
    private BigDecimal mmPerScatto;

    // ===== Heartbeat, dati e firmware: credenziali ricevute con la registrazione =====

    @JsonProperty("id_stazione")
    private Long idStazione;

    private String token;

    // ===== Solo dati: un valore null indica un sensore guasto =====

    // Ora in cui è stata fatta la misura (secondi Unix), diversa da quella di arrivo se la stazione era senza rete.
    // null se la stazione non conosce l'ora
    @JsonProperty("ts_misura")
    private Long tsMisura;

    // Aria (DHT11): temperatura in °C e umidità in %
    @JsonProperty("temp_aria")
    private Double tempAria;

    @JsonProperty("umid_aria")
    private Double umidAria;

    // Suolo (sonda 7 in 1): temperatura in °C e umidità in %
    @JsonProperty("temp_suolo")
    private Double tempSuolo;

    @JsonProperty("umid_suolo")
    private Double umidSuolo;

    // Conducibilità elettrica in µS/cm
    @JsonProperty("ec_suolo")
    private Integer ecSuolo;

    // null anche con la sonda funzionante, se il terreno è troppo secco (umidità sotto il 15%)
    @JsonProperty("ph_suolo")
    private Double phSuolo;

    // Azoto, fosforo e potassio in mg/kg, valori solo indicativi
    private Integer azoto;
    private Integer fosforo;
    private Integer potassio;

    // Scatti del pluviometro dall'ultimo invio confermato
    private Integer scatti;

    // Esito della lettura dei due sensori
    @JsonProperty("dht_ok")
    private Boolean dhtOk;

    @JsonProperty("npk_ok")
    private Boolean npkOk;

    // true se la misura è stata richiesta dall'utente con "Misura ora"
    private Boolean forzata;
}
