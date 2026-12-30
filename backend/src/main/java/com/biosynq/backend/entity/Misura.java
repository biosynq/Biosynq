package com.biosynq.backend.entity;

import jakarta.persistence.*;
import lombok.Data;
import java.time.OffsetDateTime;

// Misura inviata da una stazione (tabella "misure"). Un valore null indica un sensore guasto o un dato non valido
@Data
@Entity
@Table(name = "misure")
public class Misura {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id_misura")
    private Long idMisura;

    @Column(name = "id_stazione", nullable = false)
    private Long idStazione;

    @Column(name = "data_ricezione", nullable = false)
    private OffsetDateTime dataRicezione = OffsetDateTime.now();   // ora della misura, o di arrivo se la stazione non la comunica

    @Column(name = "temperatura_aria")
    private Double temperaturaAria;                         // °C

    @Column(name = "umidita_aria")
    private Double umiditaAria;                             // %

    @Column(name = "temperatura_suolo")
    private Double temperaturaSuolo;                        // °C

    @Column(name = "umidita_suolo")
    private Double umiditaSuolo;                            // %

    @Column(name = "ec_suolo")
    private Integer ecSuolo;                                // conducibilità elettrica in µS/cm

    @Column(name = "ph_suolo")
    private Double phSuolo;

    // Azoto, fosforo e potassio in mg/kg, valori solo indicativi
    @Column(name = "azoto")
    private Integer azoto;

    @Column(name = "fosforo")
    private Integer fosforo;

    @Column(name = "potassio")
    private Integer potassio;

    @Column(name = "scatti", nullable = false)
    private Integer scatti = 0;                             // scatti del pluviometro dalla misura precedente

    @Column(name = "dht_ok", nullable = false)
    private Boolean dhtOk;                                  // false se il sensore dell'aria non risponde

    @Column(name = "npk_ok", nullable = false)
    private Boolean npkOk;                                  // false se la sonda del suolo non risponde

    @Column(name = "rssi")
    private Integer rssi;                                   // segnale Wi-Fi in dBm

    @Column(name = "uptime_s")
    private Long uptimeS;                                   // secondi dall'accensione della scheda

    @Column(name = "forzata", nullable = false)
    private Boolean forzata = false;                        // true se richiesta con "Misura ora"
}