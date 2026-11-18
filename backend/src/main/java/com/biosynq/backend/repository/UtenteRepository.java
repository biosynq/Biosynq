package com.biosynq.backend.repository;

import com.biosynq.backend.entity.Utente;
import org.springframework.data.jpa.repository.JpaRepository;

// legge e scrive sulla tabella "utenti" 
public interface UtenteRepository extends JpaRepository<Utente, Long> {
}