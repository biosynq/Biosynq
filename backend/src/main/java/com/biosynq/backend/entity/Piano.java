package com.biosynq.backend.entity;

import jakarta.persistence.*; // Importa le annotazioni e le classi JPA per collegare le classi Java alle tabelle del database.
import lombok.Data;          // Importa @Data di Lombok, che genera automaticamente getter, setter, toString(), equals() e hashCode().
import java.math.BigDecimal; // Importa BigDecimal, utilizzato per rappresentare numeri decimali con elevata precisione.

@Data
@Entity
@Table(name = "piani")
public class Piano {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id_piano")
    private Long idPiano;

    @Column(name = "nome", nullable = false, unique=true)
    private String nome;

    @Column(name = "durata_mesi")
    private Integer durataMesi;                         // null = senza scadenza (es. Base)

    @Column(name = "max_analisi_ai", nullable = false)
    private Integer maxAnalisiAi;

    @Column(name = "max_letture_forzate", nullable = false)
    private Integer maxLettureForzate;

    @Column(name = "max_stazioni", nullable = false)
    private Integer maxStazioni;

    @Column(name = "max_campi", nullable = false)
    private Integer maxCampi;

    @Column(name = "costo", nullable = false)
    private BigDecimal costo;

    @Column(name = "giorni_storico", nullable = false)
    private Integer giorniStorico;
}