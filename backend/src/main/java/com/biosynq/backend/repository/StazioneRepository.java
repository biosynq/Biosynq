package com.biosynq.backend.repository;

import com.biosynq.backend.entity.Stazione;
import org.springframework.data.jpa.repository.JpaRepository;

// legge e scrive sulla tabella "stazioni" 
public interface StazioneRepository extends JpaRepository<Stazione, Long> {
}