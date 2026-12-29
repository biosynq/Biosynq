package com.biosynq.backend.service;

import com.biosynq.backend.entity.Coltura;
import com.biosynq.backend.repository.ColturaRepository;
import org.springframework.stereotype.Service;

import java.util.List;

// Il service è dove sta la logica, cioè i ragionamenti. Il controller riceve la richiesta,
// il service decide cosa fare, il repository parla col database.
// Per le colture non c'è niente da calcolare e questo passa solo la richiesta al repository,
// però lo teniamo lo stesso perché il controller non deve mai parlare direttamente col repository.
// Service dice a Spring di creare lui questo oggetto e di passarlo a chi lo chiede
@Service
public class ColturaService {

    // il repository della tabella colture. final perché si assegna una volta sola, nel costruttore
    private final ColturaRepository colturaRepository;

    // non scriviamo mai new ColturaService(...): quando parte il backend Spring crea
    // il repository e lo passa lui a questo costruttore (si chiama iniezione delle dipendenze)
    public ColturaService(ColturaRepository colturaRepository) {
        this.colturaRepository = colturaRepository;
    }

    // tutte le colture, findAll ce lo dà già JpaRepository (SELECT * FROM colture)
    public List<Coltura> trovaTutte() {
        return colturaRepository.findAll();
    }
}
