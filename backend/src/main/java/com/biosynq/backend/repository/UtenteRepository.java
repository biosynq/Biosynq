package com.biosynq.backend.repository;

import com.biosynq.backend.entity.Utente;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;  // Una "scatola" che può contenere l'utente oppure essere vuota.

// legge e scrive sulla tabella "utenti" (nome utente con tutte le info necessarie per login, navigazione e utilizzo della web app)
public interface UtenteRepository extends JpaRepository<Utente, Long> {

    // Cerca l'utente proprietario di quella chiave (diventa: SELECT * FROM utenti WHERE chiave_utente_stazioni = ?).
    // Serve alla registrazione: l'api_key inviata dall'ESP32 ci dice a QUALE utente appartiene la stazione.
    // Se l'Optional è vuoto la chiave è sbagliata e la registrazione va rifiutata (HTTP 403).
    Optional<Utente> findByChiaveUtenteStazioni(String chiaveUtenteStazioni);
}