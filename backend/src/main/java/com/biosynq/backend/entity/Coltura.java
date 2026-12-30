package com.biosynq.backend.entity;

import jakarta.persistence.*;
import lombok.Data;

// Coltura con le soglie ideali usate per calcolare lo stato della stazione (tabella "colture")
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

    // Umidità ideale del suolo (%)
    @Column(name = "umid_suolo_min", nullable = false)
    private Double umidSuoloMin;

    @Column(name = "umid_suolo_max", nullable = false)
    private Double umidSuoloMax;

    // pH ideale del suolo: usato solo per i consigli AI, non per il colore della stazione
    @Column(name = "ph_min", nullable = false)
    private Double phMin;

    @Column(name = "ph_max", nullable = false)
    private Double phMax;

    // Temperatura ideale dell'aria (°C)
    @Column(name = "temp_aria_min", nullable = false)
    private Double tempAriaMin;

    @Column(name = "temp_aria_max", nullable = false)
    private Double tempAriaMax;

    // Temperatura del suolo (°C) sotto la quale c'è rischio gelo
    @Column(name = "temp_gelo", nullable = false)
    private Double tempGelo;
}