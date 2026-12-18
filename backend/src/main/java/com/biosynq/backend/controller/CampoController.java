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

// Indirizzi dei campi usati dal sito. Tutti sotto /api/** → serve il login (vedi SicurezzaConfig).
// Stesso indirizzo, TIPO di richiesta diverso → metodo diverso:
//   GET    /api/v1/campi      → elenco          (leggi)
//   POST   /api/v1/campi      → crea            (aggiungi)
//   PUT    /api/v1/campi/{id} → rinomina        (sostituisci)
//   DELETE /api/v1/campi/{id} → elimina         (cancella)
//   PUT    /api/v1/campi/{id}/perimetro → salva il contorno disegnato sulla mappa
@RestController
public class CampoController {

    private final CampoService campoService;

    public CampoController(CampoService campoService) {
        this.campoService = campoService;
    }

    @GetMapping("/api/v1/campi")
    public List<CampoDto> elenco(Principal principal) {
        return campoService.elenco(principal.getName());
    }

    // 201 Created, come la registrazione: qualcosa di nuovo è nato nel database.
    @PostMapping("/api/v1/campi")
    @ResponseStatus(HttpStatus.CREATED)
    public CampoDto crea(@Valid @RequestBody NomeCampoDto dati, Principal principal) {
        return campoService.crea(principal.getName(), dati.nomeCampo());
    }

    // PUT = "sostituisci questa risorsa con quello che ti mando" (qui: il nome del campo {id}).
    @PutMapping("/api/v1/campi/{id}")
    public CampoDto rinomina(@PathVariable Long id, @Valid @RequestBody NomeCampoDto dati, Principal principal) {
        return campoService.rinomina(principal.getName(), id, dati.nomeCampo());
    }

    // Indirizzo diverso dalla rinomina (/perimetro in fondo): il sito manda solo gli angoli, non il nome.
    // PUT perché sostituisce il perimetro vecchio, se c'era.
    @PutMapping("/api/v1/campi/{id}/perimetro")
    public CampoDto salvaPerimetro(@PathVariable Long id, @Valid @RequestBody PerimetroDto dati, Principal principal) {
        return campoService.salvaPerimetro(principal.getName(), id, dati.punti());
    }

    // 204 No Content = "fatto, e non ho niente da mandarti indietro" (il campo non esiste più).
    @DeleteMapping("/api/v1/campi/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void elimina(@PathVariable Long id, Principal principal) {
        campoService.elimina(principal.getName(), id);
    }
}
