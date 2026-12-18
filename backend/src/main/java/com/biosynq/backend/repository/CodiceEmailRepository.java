package com.biosynq.backend.repository;

import com.biosynq.backend.entity.CodiceEmail;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

// Legge e scrive sulla tabella "codici_email" (i link mandati per email).
public interface CodiceEmailRepository extends JpaRepository<CodiceEmail, Long> {

    // Il link cliccato: cerca il codice, ma solo del tipo giusto.
    // SELECT * FROM codici_email WHERE codice = ? AND tipo = ?
    // Il tipo serve perché un codice di CONFERMA non deve poter cambiare la password (e viceversa).
    // Vuoto → il service risponde "link non valido".
    Optional<CodiceEmail> findByCodiceAndTipo(String codice, String tipo);
}
