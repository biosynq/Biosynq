package com.biosynq.backend.repository;

import com.biosynq.backend.entity.Misura;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;   // Per scrivere a mano una query che con il solo nome del metodo non si può fare.
import org.springframework.data.repository.query.Param; // Collega un parametro del metodo a un ":nome" dentro la query.

import java.time.OffsetDateTime;
import java.util.Optional;

// legge e scrive sulla tabella "misure" (i parametri che l'ESP misura)
public interface MisuraRepository extends JpaRepository<Misura, Long> {

    // L'ultima misura ricevuta da una stazione (per la carta della Home).
    // SELECT * FROM misure WHERE id_stazione = ? ORDER BY data_ricezione DESC LIMIT 1
    // Optional perché una stazione appena attivata potrebbe non aver ancora mandato misure.
    Optional<Misura> findFirstByIdStazioneOrderByDataRicezioneDesc(Long idStazione);

    // Somma degli scatti del pluviometro ricevuti DOPO un certo istante (es. "24 ore fa").
    // I mm si calcolano poi nel service: scatti × mm_per_scatto della stazione.
    // Con il nome del metodo non si può fare una SOMMA, quindi la query la scriviamo noi con @Query.
    // Non è SQL ma JPQL: assomiglia all'SQL, però usa i nomi JAVA (classe Misura, campo idStazione)
    // invece di quelli del database (tabella misure, colonna id_stazione); Hibernate la traduce in SQL.
    // COALESCE(..., 0) = se non c'è nessuna misura SUM darebbe null: in quel caso restituisci 0.
    @Query("SELECT COALESCE(SUM(m.scatti), 0) FROM Misura m " +
           "WHERE m.idStazione = :idStazione AND m.dataRicezione > :da")
    long sommaScattiDopo(@Param("idStazione") Long idStazione, @Param("da") OffsetDateTime da);
}
