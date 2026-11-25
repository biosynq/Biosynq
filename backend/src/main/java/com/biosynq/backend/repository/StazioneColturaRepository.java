package com.biosynq.backend.repository;

import com.biosynq.backend.entity.StazioneColtura;
import com.biosynq.backend.entity.StazioneColturaId;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

// legge e scrive sulla tabella "stazioni_colture" (quali colture ci sono all' interno di una stazione)
public interface StazioneColturaRepository extends JpaRepository<StazioneColtura, StazioneColturaId> {

    // Le righe della tabella ponte di una stazione, cioè quali colture ha.
    // SELECT * FROM stazioni_colture WHERE id_stazione = ?
    // Ogni riga contiene solo i due id (stazione, coltura): i nomi si prendono poi da ColturaRepository.
    List<StazioneColtura> findByIdStazione(Long idStazione);
}
