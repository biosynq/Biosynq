package com.biosynq.backend.repository;

import com.biosynq.backend.entity.StazioneColtura;
import com.biosynq.backend.entity.StazioneColturaId;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

// legge e scrive sulla tabella "stazioni_colture" (quali colture ci sono all' interno di una stazione)
// qui l'id non è un numero solo ma la coppia (stazione, coltura), per questo c'è StazioneColturaId
public interface StazioneColturaRepository extends JpaRepository<StazioneColtura, StazioneColturaId> {

    // le colture di una stazione, prese dalla tabella ponte (quella che collega stazioni e colture):
    //   SELECT * FROM stazioni_colture WHERE id_stazione = ?
    // in ogni riga ci sono solo i due id, stazione e coltura. I nomi delle colture
    // poi si vanno a prendere con ColturaRepository
    List<StazioneColtura> findByIdStazione(Long idStazione);
}
