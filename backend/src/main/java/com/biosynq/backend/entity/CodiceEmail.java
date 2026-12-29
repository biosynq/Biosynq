package com.biosynq.backend.entity;

import jakarta.persistence.*;
import lombok.Data;

import java.time.OffsetDateTime;

// Una riga della tabella codici_email, cioè un link che abbiamo mandato per email
// (per confermare la registrazione oppure per la password dimenticata).
// Data è di Lombok e scrive da solo getter e setter, Entity dice che la classe è una tabella,
// Table dice quale, Column collega ogni campo alla sua colonna
@Data
@Entity
@Table(name = "codici_email")
public class CodiceEmail {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id_codice")
    private Long idCodice;

    @Column(name = "id_utente", nullable = false)
    private Long idUtente;

    @Column(name = "codice", nullable = false, unique = true)
    private String codice;          // l'impronta (SHA-256) del codice del link, il codice vero non lo salviamo mai

    @Column(name = "tipo", nullable = false)
    private String tipo;            // "CONFERMA" oppure "PASSWORD", nel database c'è un CHECK che accetta solo questi

    @Column(name = "scadenza", nullable = false)
    private OffsetDateTime scadenza;

    @Column(name = "usato", nullable = false)
    private Boolean usato = false;  // un link si può usare una volta sola

    @Column(name = "data_creazione", nullable = false)
    private OffsetDateTime dataCreazione = OffsetDateTime.now();
}
