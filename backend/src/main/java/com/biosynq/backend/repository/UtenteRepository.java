package com.biosynq.backend.repository;

import com.biosynq.backend.entity.Utente;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

// legge e scrive sulla tabella "utenti" (nome utente con tutte le info necessarie per login, navigazione e utilizzo della web app)
public interface UtenteRepository extends JpaRepository<Utente, Long> {

    // Cerca l'utente a cui appartiene la chiave inviata dalla stazione durante la registrazione.
    // SELECT * FROM utenti WHERE chiave_utente_stazioni = ?
    Optional<Utente> findByChiaveUtenteStazioni(String chiaveUtenteStazioni);

    // C'è già un utente con questa email? (diventa: SELECT COUNT(*) > 0 FROM utenti WHERE email = ?).
    // Serve alla registrazione: due account con la stessa email non sono ammessi (UNIQUE nel database).
    boolean existsByEmail(String email);

    // Cerca l'utente per email (diventa: SELECT * FROM utenti WHERE email = ?).
    // Serve al login (trovare il password_hash da confrontare) e al profilo ("chi sono io").
    Optional<Utente> findByEmail(String email);
}