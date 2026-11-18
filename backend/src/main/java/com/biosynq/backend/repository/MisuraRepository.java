package com.biosynq.backend.repository;

import com.biosynq.backend.entity.Misura;
import org.springframework.data.jpa.repository.JpaRepository;

// legge e scrive sulla tabella "misure" (i parametri che l'ESP misura)
public interface MisuraRepository extends JpaRepository<Misura, Long> {
}