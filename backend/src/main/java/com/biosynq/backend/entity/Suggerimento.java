package com.biosynq.backend.entity;

import jakarta.persistence.*;       // Importa tutte le annotazioni e le classi di Jakarta Persistence (JPA), utilizzate per collegare le classi Java al database.
import lombok.Data;                 // Importa @Data di Lombok, che genera automaticamente getter, setter, equals(), hashCode() e toString().
import java.time.OffsetDateTime;    // Importa OffsetDateTime, classe utilizzata per gestire date e orari con informazioni sul fuso orario (UTC offset).
import org.hibernate.annotations.JdbcTypeCode; // Importa @JdbcTypeCode, utilizzata per specificare il tipo SQL con cui Hibernate deve gestire un campo.
import org.hibernate.type.SqlTypes;          // Importa SqlTypes, che contiene le costanti per identificare i tipi di dato SQL.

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
    private String tipoAnalisi; // AUTOMATICA / MANUALE

    @Column(name = "urgenza", nullable = false)
    private String urgenza; // INFO / ATTENZIONE / PERICOLO

    @Column(name = "titolo", nullable = false)
    private String titolo;

    @Column(name = "testo", nullable = false)
    private String testo;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "parametri_passati", nullable = false)
    private String parametriPassati; // JSON con i dati su cui si basa il suggerimento

    @Column(name = "letta", nullable = false)
    private Boolean letta = false;

    @Column(name = "data_creazione", nullable = false)
    private OffsetDateTime dataCreazione = OffsetDateTime.now();
}