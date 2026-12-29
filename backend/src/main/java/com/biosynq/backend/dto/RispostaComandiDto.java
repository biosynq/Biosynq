package com.biosynq.backend.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Data;

// Risposta inviata all'ESP32 dopo ogni heartbeat e invio dati, con i comandi per la stazione.
// Esempio: {"attivo":true,"intervallo_ms":3600000,"heartbeat_ms":60000,"ora":1798455600}
// I campi null non vengono scritti nel JSON: per il firmware una chiave assente significa "nessun cambiamento".
@Data
@JsonInclude(JsonInclude.Include.NON_NULL)
public class RispostaComandiDto {

    // true se la stazione non è riconosciuta e deve registrarsi di nuovo: in quel caso è l'unico campo inviato
    @JsonProperty("registrazione_richiesta")
    private Boolean registrazioneRichiesta;

    // false = in pausa: la stazione continua con gli heartbeat ma non invia misure
    private Boolean attivo;

    // Intervallo tra due misure (il firmware accetta da 5000 a 86400000 ms)
    @JsonProperty("intervallo_ms")
    private Integer intervalloMs;

    // Intervallo tra due heartbeat (il firmware accetta da 5000 a 3600000 ms)
    @JsonProperty("heartbeat_ms")
    private Integer heartbeatMs;

    // Ora del server in secondi Unix, con cui la stazione regola il proprio orologio
    private Long ora;

    // ===== Aggiornamento del firmware a distanza: presenti solo se c'è una versione nuova =====

    // Numero della build: la stazione la installa solo se è più alto del suo
    @JsonProperty("agg_build")
    private Integer aggBuild;

    // Dimensione del file in byte
    @JsonProperty("agg_byte")
    private Integer aggByte;

    // Hash SHA-256 del file, per verificare che sia arrivato integro
    @JsonProperty("agg_sha256")
    private String aggSha256;

    // Firma digitale, per verificare che il file provenga dal team
    @JsonProperty("agg_firma")
    private String aggFirma;

    // ===== Comandi da eseguire una sola volta =====

    // Misura immediata ("Misura ora" dal sito)
    @JsonProperty("forza_lettura")
    private Boolean forzaLettura;

    // I comandi seguenti sono già supportati dal firmware ma non ancora inviati dal server

    // Riavvio della scheda
    @JsonProperty("forza_reboot")
    private Boolean forzaReboot;

    // Azzeramento degli scatti di pioggia non ancora inviati
    @JsonProperty("reset_pioggia")
    private Boolean resetPioggia;

    // Cambio della rete Wi-Fi (il firmware lo accetta solo su https)
    @JsonProperty("nuovo_ssid")
    private String nuovoSsid;

    @JsonProperty("nuova_pass")
    private String nuovaPass;
}
