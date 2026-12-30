package com.biosynq.backend.entity;

import jakarta.persistence.*;
import lombok.Data;
import java.math.BigDecimal;

// Piano di abbonamento con i relativi limiti (tabella "piani")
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
    private Integer durataMesi;                         // null = senza scadenza

    @Column(name = "max_analisi_ai", nullable = false)
    private Integer maxAnalisiAi;                       // al giorno, per stazione

    @Column(name = "max_letture_forzate", nullable = false)
    private Integer maxLettureForzate;                  // al giorno, per stazione

    @Column(name = "max_stazioni", nullable = false)
    private Integer maxStazioni;

    @Column(name = "max_campi", nullable = false)
    private Integer maxCampi;

    @Column(name = "costo", nullable = false)
    private BigDecimal costo;                           // solo informativo, i pagamenti non sono gestiti

    @Column(name = "giorni_storico", nullable = false)
    private Integer giorniStorico;                      // giorni di misure consultabili nei grafici
}