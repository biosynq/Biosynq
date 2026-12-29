package com.biosynq.backend.entity;

import jakarta.persistence.*;
import lombok.Data;
import java.time.OffsetDateTime;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

// Consiglio generato dall'AI per una stazione (tabella "suggerimenti")
@Data
@Entity
@Table(name = "suggerimenti")
public class Suggerimento {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id_suggerimento")
    private Long idSuggerimento;

    @Column(name = "id_stazione", nullable = false)
    private Long idStazione;

    @Column(name = "tipo_analisi", nullable = false)
    private String tipoAnalisi;         // AUTOMATICA o MANUALE

    @Column(name = "urgenza", nullable = false)
    private String urgenza;             // INFO, ATTENZIONE o PERICOLO

    @Column(name = "titolo", nullable = false)
    private String titolo;

    @Column(name = "testo", nullable = false)
    private String testo;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "parametri_passati", nullable = false)
    private String parametriPassati;    // dati in JSON su cui si basa il consiglio

    @Column(name = "letta", nullable = false)
    private Boolean letta = false;

    @Column(name = "data_creazione", nullable = false)
    private OffsetDateTime dataCreazione = OffsetDateTime.now();
}