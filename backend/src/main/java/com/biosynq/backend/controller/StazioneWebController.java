package com.biosynq.backend.controller;

import com.biosynq.backend.dto.CartaStazioneDto;
import com.biosynq.backend.dto.ConnessioneDto;
import com.biosynq.backend.dto.DettaglioStazioneDto;
import com.biosynq.backend.dto.LettureForzateDto;
import com.biosynq.backend.dto.ModificaStazioneDto;
import com.biosynq.backend.dto.PuntoGraficoDto;
import com.biosynq.backend.dto.RichiesteAiDto;
import com.biosynq.backend.service.StazioneWebService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.security.Principal;
import java.util.List;

// Gli indirizzi delle stazioni che usa il sito (React).
// Quelli che usa la stazione vera (ESP32) invece stanno in StazioneController, l'ha fatto Gabri.
// Sono tutti sotto /api/ quindi ci vuole il login (vedi SicurezzaConfig)
@RestController
public class StazioneWebController {

    private final StazioneWebService stazioneWebService;

    // il service ce lo passa Spring, come negli altri controller
    public StazioneWebController(StazioneWebService stazioneWebService) {
        this.stazioneWebService = stazioneWebService;
    }

    // GET /api/v1/stazioni, le carte della Home dell'utente che ha fatto il login.
    // Chi è l'utente lo prendiamo dal Principal (che arriva dal cookie del login) e non da un parametro
    // mandato dal browser, così nessuno può chiedere le stazioni di un altro
    @GetMapping("/api/v1/stazioni")
    public List<CartaStazioneDto> carte(Principal principal) {
        return stazioneWebService.carteDellUtente(principal.getName());
    }

    // GET /api/v1/stazioni/2 dà i dati della pagina della stazione 2.
    // {id} nell'indirizzo è un buco, PathVariable prende quello che c'è scritto lì e lo mette in id.
    // È la stessa idea di /stazione/:id con useParams() in React.
    // Il testo "2" lo trasforma in Long Spring da solo, e se uno scrive "abc" risponde 400
    @GetMapping("/api/v1/stazioni/{id}")
    public DettaglioStazioneDto dettaglio(@PathVariable Long id, Principal principal) {
        return stazioneWebService.dettaglio(principal.getName(), id);
    }

    // PUT /api/v1/stazioni/2 modifica nome, campo e colture della stazione 2 (FE-7).
    // L'indirizzo è uguale a quello del GET sopra, cambia il tipo: GET legge e PUT sostituisce, come per i campi.
    // Rimanda indietro la pagina della stazione già aggiornata.
    // Gli errori possibili: 400 se i dati non vanno bene, 404 se la stazione non è dell'utente,
    // 409 (conflitto) se la stazione è ancora IN_ATTESA e non si può modificare
    @PutMapping("/api/v1/stazioni/{id}")
    public DettaglioStazioneDto modifica(@PathVariable Long id, @Valid @RequestBody ModificaStazioneDto dati,
                                         Principal principal) {
        return stazioneWebService.modifica(principal.getName(), id, dati);
    }

    // GET /api/v1/stazioni/2/misure?periodo=7g dà i punti del grafico.
    // RequestParam legge quello che c'è dopo il ? nell'indirizzo, qui periodo=7g.
    // con defaultValue, se il browser non mette ?periodo= si usa "24h"
    @GetMapping("/api/v1/stazioni/{id}/misure")
    public List<PuntoGraficoDto> misure(@PathVariable Long id,
                                        @RequestParam(defaultValue = "24h") String periodo,
                                        Principal principal) {
        return stazioneWebService.misure(principal.getName(), id, periodo);
    }

    // POST /api/v1/stazioni/2/misura-ora, quando si preme il bottone "Misura ora".
    // Se va bene risponde 204, ma vuol dire solo che la richiesta è in coda: la misura ancora non c'è,
    // arriva quando la stazione si fa sentire (più o meno entro un minuto).
    // Errori: 404 se non è dell'utente, 409 se la stazione è offline o non attiva,
    // 429 (troppe richieste) se le letture di oggi sono finite
    @PostMapping("/api/v1/stazioni/{id}/misura-ora")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void misuraOra(@PathVariable Long id, Principal principal) {
        stazioneWebService.misuraOra(principal.getName(), id);
    }

    // GET /api/v1/stazioni/2/misura-ora, risponde tipo { "rimaste": 4, "limite": 5 }.
    // Stesso indirizzo del POST qui sopra, ma il POST chiede una misura e il GET dice quante ne restano oggi
    @GetMapping("/api/v1/stazioni/{id}/misura-ora")
    public LettureForzateDto lettureForzate(@PathVariable Long id, Principal principal) {
        return stazioneWebService.lettureForzate(principal.getName(), id);
    }

    // GET /api/v1/stazioni/2/connessione, risponde tipo { "online": true, "ultimoContatto": "..." }.
    // La pagina lo chiede ogni 15 secondi, per questo l'abbiamo fatto a parte: è piccolo e veloce,
    // e non dobbiamo richiedere ogni volta tutto il dettaglio della stazione
    @GetMapping("/api/v1/stazioni/{id}/connessione")
    public ConnessioneDto connessione(@PathVariable Long id, Principal principal) {
        return stazioneWebService.connessione(principal.getName(), id);
    }

    // GET /api/v1/stazioni/2/richieste-ai, risponde tipo { "rimaste": 2, "limite": 3 }.
    // È il contatore vicino al bottone "Chiedi un consiglio" (FE-6)
    @GetMapping("/api/v1/stazioni/{id}/richieste-ai")
    public RichiesteAiDto richiesteAi(@PathVariable Long id, Principal principal) {
        return stazioneWebService.richiesteAi(principal.getName(), id);
    }
}
