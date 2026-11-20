package com.biosynq.backend.repository;

import com.biosynq.backend.entity.Stazione;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;  // Una "scatola" che può contenere la stazione oppure essere vuota.

// legge e scrive sulla tabella "stazioni" (posizione della stazione, utente a cui è associata e altre info come mm per scatto ecc)
public interface StazioneRepository extends JpaRepository<Stazione, Long> {

    // Cerca la stazione con quel MAC (diventa: SELECT * FROM stazioni WHERE mac = ?).
    // Serve alla registrazione: se il MAC esiste già si riusa la stessa stazione, altrimenti se ne crea una nuova.
    // Optional perché la stazione potrebbe non esserci (prima registrazione di quella scheda).
    Optional<Stazione> findByMac(String mac);
}