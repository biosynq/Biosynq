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

    // ===== Campi presenti SOLO nell'heartbeat (dal firmware 1.0.0+1): finiscono nel log del server =====

    // Perché la scheda si è riavviata l'ultima volta: "corrente", "programmato", "watchdog", "errore", "tensione", "altro".
    @JsonProperty("causa_riavvio")
    private String causaRiavvio;

    // Il minimo di memoria RAM libera toccato dall'accensione (byte): se scende sempre, il programma ha una perdita.
    @JsonProperty("memoria_minima")
    private Long memoriaMinima;

    // Quante misure la stazione ha da parte perché non è ancora riuscita a consegnarle.
    @JsonProperty("misure_in_attesa")
    private Integer misureInAttesa;

    // ===== Campi presenti SOLO nella registrazione =====

    // La chiave dell'utente inserita nel portale della stazione (= utenti.chiave_utente_stazioni).
    @JsonProperty("api_key")
    private String apiKey;

    // Taratura del pluviometro: quanti mm di pioggia vale ogni scatto (0.2794 di fabbrica).
    @JsonProperty("mm_per_scatto")
    private BigDecimal mmPerScatto;

    // ===== Campi presenti in HEARTBEAT e DATI (dopo la registrazione) =====

    // L'ID che il server ha assegnato alla stazione durante la registrazione.
    @JsonProperty("id_stazione")
    private Long idStazione;

    // Il token segreto che il server ha consegnato alla stazione durante la registrazione.
    // Insieme a mac e idStazione dimostra che il pacchetto arriva da una stazione autorizzata.
    private String token;

    // ===== Campi presenti SOLO nei DATI =====
    // Ognuno può arrivare null se il sensore è guasto: per questo usiamo tutti i tipi wrapper.

    // Ora in cui la misura è stata FATTA (secondi Unix), sull'orologio che le abbiamo dato noi con "ora".
    // È diversa dall'ora di arrivo quando la stazione era senza Internet e consegna in ritardo.
    // null = firmware vecchio, oppure la stazione non conosce ancora l'ora.
    @JsonProperty("ts_misura")
    private Long tsMisura;

    // DHT11: temperatura (°C) e umidità (%) dell'aria.
    @JsonProperty("temp_aria")
    private Double tempAria;

    @JsonProperty("umid_aria")
    private Double umidAria;

    // Sonda 7-in-1: temperatura (°C, anche negativa) e umidità (%) del suolo.
    @JsonProperty("temp_suolo")
    private Double tempSuolo;

    @JsonProperty("umid_suolo")
    private Double umidSuolo;

    // Conducibilità elettrica del suolo in µS/cm (numero intero).
    @JsonProperty("ec_suolo")
    private Integer ecSuolo;

    // pH del suolo: null anche se la sonda funziona ma il terreno è troppo secco (< 15%).
    @JsonProperty("ph_suolo")
    private Double phSuolo;

    // Azoto, fosforo, potassio in mg/kg (interi, solo indicativi).
    private Integer azoto;
    private Integer fosforo;
    private Integer potassio;

    // Scatti del pluviometro dall'ultimo invio confermato (un incremento, non un totale). Mai null.
    private Integer scatti;

    @JsonProperty("dht_ok")
    private Boolean dhtOk;

    @JsonProperty("npk_ok")
    private Boolean npkOk;

    // true se questa lettura è stata chiesta dall'utente con "Misura ora" (comando forza_lettura),
    // false se è una lettura normale a intervallo. Serve a contare le letture forzate (limite del piano).
    // Boolean e non boolean: il firmware 1.0.0 non manda questo campo → arriva null → il service lo tratta come false.
    // Il nome Java e la chiave JSON coincidono ("forzata"), quindi non serve @JsonProperty.
    private Boolean forzata;
}
