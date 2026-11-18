package com.biosynq.backend.repository;

import com.biosynq.backend.entity.Abbonamento;
import org.springframework.data.jpa.repository.JpaRepository;

// legge e scrive sulla tabella "abbonamenti" (riporta quale piano ha o ha avuto un utente)
public interface AbbonamentoRepository extends JpaRepository<Abbonamento, Long> {
}