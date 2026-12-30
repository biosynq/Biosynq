package com.biosynq.backend.controller;

import com.biosynq.backend.entity.Coltura;
import com.biosynq.backend.service.ColturaService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

// Il controller è la "porta d'ingresso" del backend: riceve le richieste del sito
// a un certo indirizzo e passa il lavoro al service.
// Questo si occupa delle colture.
// RestController vuol dire che quello che restituiscono i metodi viene mandato al browser come JSON
@RestController
public class ColturaController {

    // il service che fa il lavoro vero. final perché una volta messo non cambia più
    private final ColturaService colturaService;

    // il costruttore: il ColturaService non lo creiamo noi con new, ce lo passa Spring
    // quando parte il backend (si chiama iniezione delle dipendenze, come per il repository nel service)
    public ColturaController(ColturaService colturaService) {
        this.colturaService = colturaService;
    }

    // chi chiede GET /api/v1/colture riceve la lista di tutte le colture.
    // per esempio la usa la pagina dove si scelgono le colture di una stazione
    @GetMapping("/api/v1/colture")
    public List<Coltura> elenco() {
        return colturaService.trovaTutte();
    }
}
