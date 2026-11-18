package com.biosynq.backend.repository;

import com.biosynq.backend.entity.StazioneColtura;
import com.biosynq.backend.entity.StazioneColturaId;
import org.springframework.data.jpa.repository.JpaRepository;

// legge e scrive sulla tabella "stazioni_colture" (quali colture ci sono all' interno di una stazione)
public interface StazioneColturaRepository extends JpaRepository<StazioneColtura, StazioneColturaId> {
}
