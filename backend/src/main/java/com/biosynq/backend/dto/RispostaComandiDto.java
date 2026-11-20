package com.biosynq.backend.dto;

import com.fasterxml.jackson.annotation.JsonInclude;   // Per decidere quali campi scrivere nel JSON di uscita.
import com.fasterxml.jackson.annotation.JsonProperty;  // Per scegliere il nome della chiave nel JSON.
import lombok.Data;                                     // Genera getter e setter.

// La risposta che il server manda all'ESP32 dopo ogni heartbeat e ogni invio dati.
// Contiene gli "ordini" per la stazione: pausa, intervalli, lettura forzata, riavvio...
// Esempio: {"attivo":true,"intervallo_ms":60000,"heartbeat_ms":15000,"forza_lettura":false}
//
// NON_NULL = i campi lasciati a null NON vengono scritti nel JSON.
// Per il firmware una chiave assente significa "nessun cambiamento", quindi
// mandiamo solo gli ordini che ci interessano davvero.
@Data
@JsonInclude(JsonInclude.Include.NON_NULL)
public class RispostaComandiDto {

    // true = la stazione non è riconosciuta (id, mac o token sbagliati):
    // deve cancellare ID e token e registrarsi di nuovo. In quel caso è l'UNICO campo inviato.
    @JsonProperty("registrazione_richiesta")
    private Boolean registrazioneRichiesta;

    // false = pausa (niente invio dati, gli heartbeat continuano); true = lavora normalmente.
    private Boolean attivo;

    // Ogni quanti millisecondi leggere i sensori e inviare i dati (il firmware accetta da 5000 a 86400000).
    @JsonProperty("intervallo_ms")
    private Integer intervalloMs;

    // Ogni quanti millisecondi mandare l'heartbeat (il firmware accetta da 5000 a 3600000).
    @JsonProperty("heartbeat_ms")
    private Integer heartbeatMs;

    // ===== Comandi "one-shot": vanno inviati UNA volta e poi azzerati nel database =====

    // true = leggi i sensori e invia i dati subito ("Misura ora" dal sito).
    @JsonProperty("forza_lettura")
    private Boolean forzaLettura;

    // true = riavvia la scheda.
    @JsonProperty("forza_reboot")
    private Boolean forzaReboot;

    // true = azzera gli scatti di pioggia non ancora inviati.
    @JsonProperty("reset_pioggia")
    private Boolean resetPioggia;

    // Nuova rete Wi-Fi da provare (accettata dal firmware solo su https).
    @JsonProperty("nuovo_ssid")
    private String nuovoSsid;

    @JsonProperty("nuova_pass")
    private String nuovaPass;
}
