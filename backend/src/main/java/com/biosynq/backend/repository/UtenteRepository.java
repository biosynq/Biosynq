package com.biosynq.backend.repository;

import com.biosynq.backend.entity.Utente;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

// legge e scrive sulla tabella "utenti" (nome utente con tutte le info necessarie per login, navigazione e utilizzo della web app)
public interface UtenteRepository extends JpaRepository<Utente, Long> {

    // Cerca l'utente a cui appartiene la chiave inviata dalla stazione durante la registrazione.
    // SELECT * FROM utenti WHERE chiave_utente_stazioni = ?
    Optional<Utente> findByChiaveUtenteStazioni(String chiaveUtenteStazioni);

    // c'è già qualcuno registrato con questa email? risponde true o false
    //   SELECT COUNT(*) > 0 FROM utenti WHERE email = ?
    // lo usiamo nella registrazione, perché due account con la stessa email non si possono avere
    // (nel database la colonna è UNIQUE)
    boolean existsByEmail(String email);

    // cerca l'utente dalla sua email
    //   SELECT * FROM utenti WHERE email = ?
    // serve al login, per prendere il password_hash da confrontare, e al profilo per sapere chi è l'utente collegato
    Optional<Utente> findByEmail(String email);
}