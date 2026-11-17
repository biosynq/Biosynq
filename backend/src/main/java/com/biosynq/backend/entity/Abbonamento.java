package com.biosynq.backend.entity;

import jakarta.persistence.*;       // Importa tutte le annotazioni e le classi di Jakarta Persistence (JPA), utilizzate per collegare le classi Java al database.
import lombok.Data;                 // Importa @Data di Lombok, che genera automaticamente getter, setter, equals(), hashCode() e toString().
import java.time.OffsetDateTime;    // Importa OffsetDateTime, classe utilizzata per gestire date e orari con informazioni sul fuso orario (UTC offset).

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
    private OffsetDateTime dataSottoscrizione = OffsetDateTime.now();       //quando viene creato il record viene settata la data odierna come data di sottoscrizione

    @Column(name = "data_scadenza")
    private OffsetDateTime dataScadenza;    // null = nessuna scadenza (piano base)

    @Column(name = "stato", nullable = false)
    private String stato = "ATTIVO";        // ATTIVO, SCADUTO, ANNULLATO
}