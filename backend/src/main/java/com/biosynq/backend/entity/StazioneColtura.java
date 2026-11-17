package com.biosynq.backend.entity;

import jakarta.persistence.*;       // Importa le annotazioni JPA per gestire il collegamento tra la classe Java e il database.
import lombok.AllArgsConstructor;  // Importa @AllArgsConstructor, che genera un costruttore con tutti gli attributi.
import lombok.Data;                // Importa @Data, che genera getter, setter, toString(), equals() e hashCode().
import lombok.NoArgsConstructor;   // Importa @NoArgsConstructor, che genera un costruttore senza parametri.

@Data
@NoArgsConstructor
@AllArgsConstructor
@Entity
@IdClass(StazioneColturaId.class) // Specifica che la chiave primaria è composta da più campi, utilizzando la classe StazioneColturaId.
@Table(name = "stazioni_colture")
public class StazioneColtura {

    @Id // Indica che questo campo è una delle parti della chiave primaria composta.
    @Column(name = "id_stazione")
    private Long idStazione;

    @Id // Indica che anche questo campo fa parte della chiave primaria composta.
    @Column(name = "id_coltura")
    private Long idColtura;
}