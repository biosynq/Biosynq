package com.biosynq.backend.repository;

import com.biosynq.backend.entity.Piano;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

// serve a leggere e scrivere sulla tabella "piani" (Free e Pro, con i limiti di ognuno)
public interface PianoRepository extends JpaRepository<Piano, Long> {

    // Trova un piano dal nome (es. "Free"): l'id lo genera il database, il nome invece è fisso e UNIQUE.
    // SELECT * FROM piani WHERE nome = ?
    Optional<Piano> findByNome(String nome);
}
