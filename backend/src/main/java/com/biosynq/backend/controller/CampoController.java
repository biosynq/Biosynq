package com.biosynq.backend.controller;

import com.biosynq.backend.dto.CampoDto;
import com.biosynq.backend.dto.NomeCampoDto;
import com.biosynq.backend.dto.PerimetroDto;
import com.biosynq.backend.service.CampoService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.security.Principal;
import java.util.List;

// Gli indirizzi che il sito usa per i campi. Stanno tutti sotto /api/ quindi serve il login
// (lo decide SicurezzaConfig).
// L'indirizzo può essere lo stesso, quello che cambia è il tipo di richiesta, e ogni tipo va a un metodo diverso:
// GET /api/v1/campi per l'elenco, POST /api/v1/campi per crearne uno,
// PUT /api/v1/campi/{id} per rinominarlo, DELETE /api/v1/campi/{id} per eliminarlo.
// Poi c'è PUT /api/v1/campi/{id}/perimetro per salvare il contorno disegnato sulla mappa
@RestController
public class CampoController {

    private final CampoService campoService;

    // anche qui il service ce lo passa Spring (come in ColturaController)
    public CampoController(CampoService campoService) {
        this.campoService = campoService;
    }

    // Principal è l'utente che ha fatto il login, lo riempie Spring da solo.
    // getName() ci dà la sua email, così il service prende solo i campi di quell'utente
    @GetMapping("/api/v1/campi")
    public List<CampoDto> elenco(Principal principal) {
        return campoService.elenco(principal.getName());
    }

    // crea un campo nuovo.
    // RequestBody prende il JSON che manda il sito e lo trasforma in un NomeCampoDto,
    // Valid fa partire i controlli scritti nel DTO (nome non vuoto, max 50 caratteri).
    // ResponseStatus(CREATED) fa rispondere 201 invece del solito 200, cioè "creato qualcosa di nuovo"
    @PostMapping("/api/v1/campi")
    @ResponseStatus(HttpStatus.CREATED)
    public CampoDto crea(@Valid @RequestBody NomeCampoDto dati, Principal principal) {
        return campoService.crea(principal.getName(), dati.nomeCampo());
    }

    // cambia il nome a un campo. PUT si usa quando si sostituisce una cosa che esiste già.
    // PathVariable prende il pezzo {id} dall'indirizzo, tipo /api/v1/campi/3 dà id = 3
    @PutMapping("/api/v1/campi/{id}")
    public CampoDto rinomina(@PathVariable Long id, @Valid @RequestBody NomeCampoDto dati, Principal principal) {
        return campoService.rinomina(principal.getName(), id, dati.nomeCampo());
    }

    // salva il perimetro. L'indirizzo è diverso dalla rinomina (c'è /perimetro in fondo)
    // perché qui il sito manda gli angoli e non il nome.
    // anche questo è PUT, perché il perimetro nuovo prende il posto di quello vecchio se c'era
    @PutMapping("/api/v1/campi/{id}/perimetro")
    public CampoDto salvaPerimetro(@PathVariable Long id, @Valid @RequestBody PerimetroDto dati, Principal principal) {
        return campoService.salvaPerimetro(principal.getName(), id, dati.punti());
    }

    // elimina il campo. Risponde 204 (NO_CONTENT), cioè "fatto, ma non c'è niente da rimandare indietro",
    // infatti il metodo è void e non restituisce niente
    @DeleteMapping("/api/v1/campi/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void elimina(@PathVariable Long id, Principal principal) {
        campoService.elimina(principal.getName(), id);
    }
}
