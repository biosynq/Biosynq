package com.biosynq.backend.entity;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

// Associazione tra stazioni e colture (tabella "stazioni_colture"): una riga per ogni coltura di una stazione
@Data
@NoArgsConstructor
@AllArgsConstructor
@Entity
@IdClass(StazioneColturaId.class)      // chiave primaria formata da id_stazione + id_coltura
@Table(name = "stazioni_colture")
public class StazioneColtura {

    @Id
    @Column(name = "id_stazione")
    private Long idStazione;

    @Id
    @Column(name = "id_coltura")
    private Long idColtura;
}