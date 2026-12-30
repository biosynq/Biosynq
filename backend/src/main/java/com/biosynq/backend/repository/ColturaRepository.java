package com.biosynq.backend.repository;

import com.biosynq.backend.entity.Coltura;
import org.springframework.data.jpa.repository.JpaRepository;

// legge e scrive sulla tabella "colture" (quella in cui semplicemente ci sono le soglie min/max dei parametri delle varie colture)
// interface: qui scriviamo solo i "titoli" dei metodi, il codice vero lo crea Spring da solo.
// extends JpaRepository<Coltura, Long> ci regala già findAll, findById, save, delete...
// Coltura è l'entity della tabella, Long è il tipo del suo id
public interface ColturaRepository extends JpaRepository<Coltura, Long> {
}