package com.biosynq.backend.repository;

import com.biosynq.backend.entity.Suggerimento;
import org.springframework.data.jpa.repository.JpaRepository;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;

// legge e scrive sulla tabella "suggerimenti" (suggerimenti dati dall'AI sulla base dei parametri riportati dai sensori e l'analisi delle soglie delle singole colture)
public interface SuggerimentoRepository extends JpaRepository<Suggerimento, Long> {

    // 1) Restituisce tutti i suggerimenti di una stazione, dal più recente al più vecchio
    // SELECT * FROM suggerimenti WHERE id_stazione = ? ORDER BY data_creazione DESC
    List<Suggerimento> findByIdStazioneOrderByDataCreazioneDesc(Long idStazione);

    // 2) Trova l'ultimo tipo di suggerimento ('Automatica' o 'Manuale') per una stazione
    // Serve per il Requisito AI-1 (Cooldown): [prima di fare una nuova analisi AUTOMATICA, controlliamo a che ora è stata creata l'ultima].
    // SELECT * FROM suggerimenti WHERE id_stazione = ? AND tipo_analisi = ? ORDER BY data_creazione DESC LIMIT 1
    Optional<Suggerimento> findFirstByIdStazioneAndTipoAnalisiOrderByDataCreazioneDesc(Long idStazione, String tipoAnalisi);

    // 3) Trova tutti i suggerimenti di una stazione in un intervallo di date
    // Serve per il Requisito AI-4 (Fallback): se Gemini non risponde o finiscono i token, [restituiamo all'utente l'ultimo consiglio salvato nel database].
    // SELECT * FROM suggerimenti WHERE id_stazione = ? ORDER BY data_creazione DESC LIMIT 1
    Optional<Suggerimento> findFirstByIdStazioneOrderByDataCreazioneDesc(Long idStazione);

    // 4) Conta quante analisi di un certo tipo ('MANUALE') sono state fatte su una stazione dopo una certa ora (es. mezzanotte di oggi).
    // Serve per il Requisito AI-2 (Limite giornaliero del piano dell'utente).
    // SELECT COUNT(*) FROM suggerimenti WHERE id_stazione = ? AND tipo_analisi = ? AND data_creazione > ?
    long countByIdStazioneAndTipoAnalisiAndDataCreazioneAfter(Long idStazione, String tipoAnalisi, OffsetDateTime inizioGiornata);

}