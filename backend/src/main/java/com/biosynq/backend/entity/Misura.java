package com.biosynq.backend.entity;

import jakarta.persistence.*;       // Importa tutte le annotazioni e le classi di Jakarta Persistence (JPA), utilizzate per collegare le classi Java al database.
import lombok.Data;                 // Importa @Data di Lombok, che genera automaticamente getter, setter, equals(), hashCode() e toString().
import java.time.OffsetDateTime;    // Importa OffsetDateTime, classe utilizzata per gestire date e orari con informazioni sul fuso orario (UTC offset).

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
    private OffsetDateTime dataRicezione = OffsetDateTime.now();

    @Column(name = "temperatura_aria")
    private Double temperaturaAria;

    @Column(name = "umidita_aria")
    private Double umiditaAria;

    @Column(name = "temperatura_suolo")
    private Double temperaturaSuolo;

    @Column(name = "umidita_suolo")
    private Double umiditaSuolo;

    @Column(name = "ec_suolo")
    private Integer ecSuolo;

    @Column(name = "ph_suolo")
    private Double phSuolo;

    @Column(name = "azoto")
    private Integer azoto;

    @Column(name = "fosforo")
    private Integer fosforo;

    @Column(name = "potassio")
    private Integer potassio;

    @Column(name = "scatti", nullable = false)
    private Integer scatti = 0;

    @Column(name = "dht_ok", nullable = false)
    private Boolean dhtOk;

    @Column(name = "npk_ok", nullable = false)
    private Boolean npkOk;

    @Column(name = "rssi")
    private Integer rssi;

    @Column(name = "uptime_s")
    private Long uptimeS;

    @Column(name = "forzata", nullable = false)
    private Boolean forzata = false;
}