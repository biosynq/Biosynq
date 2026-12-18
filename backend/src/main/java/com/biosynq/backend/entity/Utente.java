package com.biosynq.backend.entity;

import jakarta.persistence.*;       // Importa tutte le annotazioni e le classi di Jakarta Persistence (JPA), utilizzate per collegare le classi Java al database.
import lombok.Data;                 // Importa @Data di Lombok, che genera automaticamente getter, setter, equals(), hashCode() e toString().
import java.time.OffsetDateTime;    // Importa OffsetDateTime, classe utilizzata per gestire date e orari con informazioni sul fuso orario (UTC offset).


@Data                       // Lombok genera automaticamente getter, setter, toString(), equals() e hashCode().
@Entity                     // Indica che la classe Java rappresenta un'entità da salvare e gestire nel database tramite JPA.
@Table(name = "utenti")     // Specifica che l'entità sarà associata alla tabella "utenti" del database.
public class Utente {
    
    @Id                                                     // Indica che questo campo rappresenta la chiave primaria (Primary Key) della tabella.
    @GeneratedValue(strategy = GenerationType.IDENTITY)     // Il valore viene generato automaticamente dal database, tramite AUTO_INCREMENT.
    @Column(name = "id_utente")                             // Specifica che il campo Java corrisponde alla colonna "id_utente" nella tabella.
    private Long idUtente;

    @Column(name = "nome_utente", nullable = false)
    private String nomeUtente;

    @Column(name = "email", nullable = false, unique = true)
    private String email;

    @Column(name = "password_hash", nullable = false)
    private String passwordHash;

    @Column(name = "ruolo", nullable = false)
    private String ruolo = "AGRICOLTORE";                   //forzare ad Agricoltore per ora (Admin o altro per sviluppi futuri)

    @Column(name = "data_creazione", nullable = false)
    private OffsetDateTime dataCreazione = OffsetDateTime.now();

    @Column(name = "chiave_utente_stazioni", nullable = false, unique = true)
    private String chiaveUtenteStazioni;

    @Column(name = "confermato", nullable = false)
    private Boolean confermato = true;                      // false = non ha ancora cliccato il link dell'email (login bloccato). Aggiunto da Francesco il 18/12

}
