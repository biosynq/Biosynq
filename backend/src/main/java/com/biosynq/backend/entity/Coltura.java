package com.biosynq.backend.entity;

import jakarta.persistence.*;       // Importa tutte le annotazioni e le classi di Jakarta Persistence (JPA), utilizzate per collegare le classi Java al database.
import lombok.Data;                 // Importa @Data di Lombok, che genera automaticamente getter, setter, equals(), hashCode() e toString().

@Data
@Entity
@Table(name = "colture")
public class Coltura {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id_coltura")
    private Long idColtura;

    @Column(name = "nome_coltura", nullable = false, unique = true)
    private String nomeColtura;

    @Column(name = "umid_suolo_min", nullable = false)
    private Double umidSuoloMin;

    @Column(name = "umid_suolo_max", nullable = false)
    private Double umidSuoloMax;

    @Column(name = "ph_min", nullable = false)
    private Double phMin;

    @Column(name = "ph_max", nullable = false)
    private Double phMax;

    @Column(name = "temp_aria_min", nullable = false)
    private Double tempAriaMin;

    @Column(name = "temp_aria_max", nullable = false)
    private Double tempAriaMax;

    @Column(name = "temp_gelo", nullable = false)
    private Double tempGelo;
}