package com.biosynq.backend.repository;

import com.biosynq.backend.entity.Piano;
import org.springframework.data.jpa.repository.JpaRepository;

// serve a leggere e scrivere sulla tabella "piani" (base, plus, pro e i vari limiti per ogni piano)
public interface PianoRepository extends JpaRepository<Piano, Long> {
}
