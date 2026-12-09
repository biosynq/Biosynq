package com.biosynq.backend.repository;

import com.biosynq.backend.entity.Abbonamento;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

// legge e scrive sulla tabella "abbonamenti" (riporta quale piano ha o ha avuto un utente)
public interface AbbonamentoRepository extends JpaRepository<Abbonamento, Long> {

    // Trova l'abbonamento di un utente in un certo stato (es. "ATTIVO").
    // Nel database l'indice unico parziale garantisce al massimo UN solo abbonamento ATTIVO per utente.
    // SELECT * FROM abbonamenti WHERE id_utente = ? AND stato = ?
    Optional<Abbonamento> findByIdUtenteAndStato(Long idUtente, String stato);
}