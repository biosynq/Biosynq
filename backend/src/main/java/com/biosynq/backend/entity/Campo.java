package com.biosynq.backend.entity;

import jakarta.persistence.*;
import lombok.Data;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import java.math.BigDecimal;
import java.time.OffsetDateTime;

// Campo coltivato di un utente, dentro cui si posizionano le stazioni (tabella "campi")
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

    // Contorno del campo in formato GeoJSON, null se non ancora disegnato sulla mappa
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "perimetro")
    private String perimetro;

    @Column(name = "superficie")
    private BigDecimal superficie;  // in ettari

    @Column(name = "data_creazione", nullable = false)
    private OffsetDateTime dataCreazione = OffsetDateTime.now();   // di default il momento della creazione

}