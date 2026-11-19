package com.biosynq.backend.service;

import com.biosynq.backend.entity.Coltura;
import com.biosynq.backend.repository.ColturaRepository;
import org.springframework.stereotype.Service;

import java.util.List;

// Logica sulle colture. Per ora passa solo la richiesta al repository:
// non c'è nulla da calcolare, ma il controller non deve mai parlare
// direttamente col repository.
@Service
public class ColturaService {

    // Il repository che legge la tabella "colture".
    // final = assegnato una volta sola, nel costruttore.
    private final ColturaRepository colturaRepository;

    // Non scriviamo mai "new ColturaService(...)": all'avvio Spring crea
    // lui il repository e lo passa a questo costruttore (iniezione delle dipendenze).
    public ColturaService(ColturaRepository colturaRepository) {
        this.colturaRepository = colturaRepository;
    }

    // Tutte le colture (diventa: SELECT * FROM colture).
    public List<Coltura> trovaTutte() {
        return colturaRepository.findAll();
    }
}
