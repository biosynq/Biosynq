package com.biosynq.backend.repository;

import com.biosynq.backend.entity.Coltura;
import org.springframework.data.jpa.repository.JpaRepository;

// legge e scrive sulla tabella "colture" (quella in cui semplicemente ci sono le soglie min/max dei parametri delle varie colture)
public interface ColturaRepository extends JpaRepository<Coltura, Long> {
}