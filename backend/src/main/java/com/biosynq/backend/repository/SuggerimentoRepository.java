package com.biosynq.backend.repository;

import com.biosynq.backend.entity.Suggerimento;
import org.springframework.data.jpa.repository.JpaRepository;

// legge e scrive sulla tabella "suggerimenti" 
public interface SuggerimentoRepository extends JpaRepository<Suggerimento, Long> {
}