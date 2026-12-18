package com.biosynq.backend.entity;

import jakarta.persistence.*;
import lombok.Data;

import java.time.OffsetDateTime;

// Una riga della tabella codici_email = UN link mandato per email
// (conferma della registrazione oppure password dimenticata).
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
    private String codice;          // IMPRONTA (SHA-256) della parte segreta del link, mai il codice in chiaro

    @Column(name = "tipo", nullable = false)
    private String tipo;            // "CONFERMA" oppure "PASSWORD" (CHECK nel database)

    @Column(name = "scadenza", nullable = false)
    private OffsetDateTime scadenza;

    @Column(name = "usato", nullable = false)
    private Boolean usato = false;  // un link vale una volta sola

    @Column(name = "data_creazione", nullable = false)
    private OffsetDateTime dataCreazione = OffsetDateTime.now();
}
