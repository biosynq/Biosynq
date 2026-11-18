package com.biosynq.backend.repository;

import com.biosynq.backend.entity.Suggerimento;
import org.springframework.data.jpa.repository.JpaRepository;

// legge e scrive sulla tabella "suggerimenti" (suggerimenti dati dall'AI sulla base dei parametri riportati dai sensori e l'analisi delle soglie delle singole colture)
public interface SuggerimentoRepository extends JpaRepository<Suggerimento, Long> {
}