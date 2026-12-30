package com.biosynq.backend.entity;

import jakarta.persistence.*;
import lombok.Data;
import java.time.OffsetDateTime;

// Abbonamento di un utente a un piano (tabella "abbonamenti")
@Data
@Entity
@Table(name = "abbonamenti")
public class Abbonamento {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id_abbonamento")
    private Long idAbbonamento;

    @Column(name = "id_piano", nullable = false)
    private Long idPiano;

    @Column(name = "id_utente", nullable = false)
    private Long idUtente;

    @Column(name = "data_sottoscrizione", nullable = false)
    private OffsetDateTime dataSottoscrizione = OffsetDateTime.now();       // di default il momento della creazione

    @Column(name = "data_scadenza")
    private OffsetDateTime dataScadenza;    // null = nessuna scadenza

    @Column(name = "stato", nullable = false)
    private String stato = "ATTIVO";        // ATTIVO, SCADUTO o ANNULLATO
}