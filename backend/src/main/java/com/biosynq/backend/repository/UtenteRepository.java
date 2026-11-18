package com.biosynq.backend.repository;

import com.biosynq.backend.entity.Utente;
import org.springframework.data.jpa.repository.JpaRepository;

// legge e scrive sulla tabella "utenti" (nome utente con tutte le info necessarie per login, navigazione e utilizzo della web app)
public interface UtenteRepository extends JpaRepository<Utente, Long> {
}