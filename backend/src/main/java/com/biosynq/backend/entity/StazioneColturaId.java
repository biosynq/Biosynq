package com.biosynq.backend.entity;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import java.io.Serializable;

// Chiave primaria composta di StazioneColtura: coppia stazione + coltura
@Data
@NoArgsConstructor      // richiesto da JPA
@AllArgsConstructor
public class StazioneColturaId implements Serializable {

    private Long idStazione;
    private Long idColtura;
}