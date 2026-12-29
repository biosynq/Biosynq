package com.biosynq.backend.entity;

import jakarta.persistence.*;
import lombok.Data;
import org.hibernate.annotations.DynamicUpdate;
import java.math.BigDecimal;
import java.time.OffsetDateTime;

// Stazione meteo ESP32 associata a un utente (tabella "stazioni")
@Data
@Entity
@DynamicUpdate      // aggiorna solo le colonne cambiate: un heartbeat non sovrascrive le modifiche fatte dal sito
@Table(name = "stazioni")
public class Stazione {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)     // id generato dal database, comunicato anche all'ESP32
    @Column(name = "id_stazione")
    private Long idStazione;

    @Column(name = "id_campo")
    private Long idCampo;                                   // null finché la stazione è in attesa

    @Column(name = "id_utente", nullable = false)
    private Long idUtente;

    @Column(name = "mac", nullable = false, unique = true)
    private String mac;                                     // identifica la scheda, in maiuscolo XX:XX:XX:XX:XX:XX

    @Column(name = "token_hash", nullable = false)
    private String tokenHash;                               // hash SHA-256 del token, mai il token in chiaro

    // IN_ATTESA finché l'utente non la conferma e la posiziona sulla mappa, poi ATTIVA (o DISATTIVA)
    @Column(name = "stato_registrazione", nullable = false)
    private String statoRegistrazione = "IN_ATTESA";

    @Column(name = "nome")
    private String nome;

    @Column(name = "latitudine")
    private Double latitudine;

    @Column(name = "longitudine")
    private Double longitudine;

    @Column(name = "firmware_version")
    private String firmwareVersion;

    @Column(name = "mm_per_scatto", nullable = false)
    private BigDecimal mmPerScatto = new BigDecimal("0.2794");    // mm di pioggia per ogni scatto del pluviometro

    @Column(name = "intervallo_misurazione_ms", nullable = false)
    private Integer intervalloMisurazioneMs = 3600000;             // una misura ogni ora

    @Column(name = "intervallo_heartbeat_ms", nullable = false)
    private Integer intervalloHeartbeatMs = 60000;                 // un segnale di presenza ogni minuto

    @Column(name = "ultimo_contatto")
    private OffsetDateTime ultimoContatto;                  // usato per capire se la stazione è offline

    @Column(name = "ultimo_rssi")
    private Integer ultimoRssi;                             // segnale Wi-Fi in dBm

    @Column(name = "ultimo_uptime_s")
    private Long ultimoUptimeS;                             // secondi dall'ultima accensione

    // VERDE, GIALLO o ROSSO in base all'ultima misura, SCONOSCIUTO se non è ancora calcolabile
    @Column(name = "stato", nullable = false)
    private String stato = "SCONOSCIUTO";

    @Column(name = "causa_stato")
    private String causaStato;                              // motivo dello stato, null se VERDE

    // true quando l'utente chiede una misura immediata, torna false dopo l'invio del comando
    @Column(name = "lettura_forzata_richiesta", nullable = false)
    private Boolean letturaForzataRichiesta = false;
}