package com.biosynq.backend.entity;

import jakarta.persistence.*;
import lombok.Data;
import java.time.OffsetDateTime;

// Utente registrato sulla piattaforma (tabella "utenti")
@Data                       // getter, setter, equals, hashCode e toString generati da Lombok
@Entity
@Table(name = "utenti")
public class Utente {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)     // id generato dal database
    @Column(name = "id_utente")
    private Long idUtente;

    @Column(name = "nome_utente", nullable = false)
    private String nomeUtente;

    @Column(name = "email", nullable = false, unique = true)
    private String email;

    @Column(name = "password_hash", nullable = false)
    private String passwordHash;                            // hash BCrypt, mai la password in chiaro

    @Column(name = "ruolo", nullable = false)
    private String ruolo = "AGRICOLTORE";                   // unico ruolo per ora, altri (es. admin) in sviluppi futuri

    @Column(name = "data_creazione", nullable = false)
    private OffsetDateTime dataCreazione = OffsetDateTime.now();

    // Chiave da inserire nel portale della stazione per associarla all'utente
    @Column(name = "chiave_utente_stazioni", nullable = false, unique = true)
    private String chiaveUtenteStazioni;

    @Column(name = "confermato", nullable = false)
    private Boolean confermato = true;                      // false = email non ancora confermata, login bloccato

}
