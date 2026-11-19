package com.biosynq.backend.controller;

import com.biosynq.backend.entity.Coltura;
import com.biosynq.backend.service.ColturaService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

// Traduce gli indirizzi web sulle colture in chiamate al service.
// @RestController = ciò che i metodi restituiscono va al browser in JSON.
@RestController
public class ColturaController {

    private final ColturaService colturaService;

    // Spring passa il service all'avvio (come il repository nel service).
    public ColturaController(ColturaService colturaService) {
        this.colturaService = colturaService;
    }

    // Chi chiede GET /api/v1/colture riceve l'elenco delle colture.
    // Serve, ad esempio, alla pagina dove si scelgono le colture di una stazione.
    @GetMapping("/api/v1/colture")
    public List<Coltura> elenco() {
        return colturaService.trovaTutte();
    }
}
