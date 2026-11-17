package com.biosynq.backend.entity;

import jakarta.persistence.*;                 // Importa le annotazioni JPA per gestire il collegamento tra le classi Java e le tabelle del database.
import lombok.Data;                          // Importa @Data di Lombok, che genera automaticamente getter, setter, toString(), equals() e hashCode().
import org.hibernate.annotations.JdbcTypeCode; // Importa @JdbcTypeCode, utilizzata per specificare il tipo SQL con cui Hibernate deve gestire un campo.
import org.hibernate.type.SqlTypes;          // Importa SqlTypes, che contiene le costanti per identificare i tipi di dato SQL.
import java.math.BigDecimal;                 // Importa BigDecimal, utilizzato per rappresentare numeri decimali con elevata precisione (es. misurazioni e valori numerici).
import java.time.OffsetDateTime;             // Importa OffsetDateTime, utilizzato per gestire date e orari comprensivi di fuso orario.

@Data
@Entity
@Table(name = "campi")
public class Campo {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id_campo")
    private Long idCampo;

    @Column(name = "id_utente", nullable = false)
    private Long idUtente;

    @Column(name = "nome_campo", nullable = false)
    private String nomeCampo;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "perimetro")
    private String perimetro;       // GeoJSON

    @Column(name = "superficie")
    private BigDecimal superficie;  // Ettari

    @Column(name = "data_creazione", nullable = false)
    private OffsetDateTime dataCreazione = OffsetDateTime.now();   //quando viene creato il record viene settata la data odierna come data di creazione

}