package com.biosynq.backend.repository;

import com.biosynq.backend.entity.Stazione;
import org.springframework.data.jpa.repository.JpaRepository;

// legge e scrive sulla tabella "stazioni" (posizione della stazione, utente a cui è associata e altre info come mm per scatto ecc)
public interface StazioneRepository extends JpaRepository<Stazione, Long> {
}