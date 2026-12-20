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

// Indirizzi delle stazioni usati dal SITO (React). Quelli dell'ESP32 sono in StazioneController (Gabri).
// Tutti sotto /api/** → serve il login (vedi SicurezzaConfig).
@RestController
public class StazioneWebController {

    private final StazioneWebService stazioneWebService;

    public StazioneWebController(StazioneWebService stazioneWebService) {
        this.stazioneWebService = stazioneWebService;
    }

    // GET /api/v1/stazioni → le carte della Home dell'utente loggato.
    // L'utente lo ricaviamo dal Principal (cioè dal cookie), mai da un parametro mandato dal browser:
    // così nessuno può chiedere le stazioni di un altro.
    @GetMapping("/api/v1/stazioni")
    public List<CartaStazioneDto> carte(Principal principal) {
        return stazioneWebService.carteDellUtente(principal.getName());
    }

    // GET /api/v1/stazioni/2 → la pagina della stazione 2.
    // {id} nell'indirizzo è un "buco": @PathVariable prende quello che c'è scritto lì e lo mette in "id".
    // È lo stesso meccanismo di /stazione/:id + useParams() in React.
    // Spring converte da solo il testo "2" in Long; se c'è scritto "abc" risponde 400.
    @GetMapping("/api/v1/stazioni/{id}")
    public DettaglioStazioneDto dettaglio(@PathVariable Long id, Principal principal) {
        return stazioneWebService.dettaglio(principal.getName(), id);
    }

    // PUT /api/v1/stazioni/2 → modifica nome, campo e colture della stazione 2 (FE-7).
    // Stesso indirizzo del GET qui sopra, tipo diverso: GET legge, PUT sostituisce (come per i campi).
    // Risponde con la pagina della stazione già aggiornata. 400 = dati non validi, 404 = non è tua,
    // 409 = stazione ancora IN_ATTESA.
    @PutMapping("/api/v1/stazioni/{id}")
    public DettaglioStazioneDto modifica(@PathVariable Long id, @Valid @RequestBody ModificaStazioneDto dati,
                                         Principal principal) {
        return stazioneWebService.modifica(principal.getName(), id, dati);
    }

    // GET /api/v1/stazioni/2/misure?periodo=7g → i punti del grafico.
    // @RequestParam legge la parte dopo il "?" (periodo=7g).
    // defaultValue: se il browser non scrive ?periodo=..., si usa "24h".
    @GetMapping("/api/v1/stazioni/{id}/misure")
    public List<PuntoGraficoDto> misure(@PathVariable Long id,
                                        @RequestParam(defaultValue = "24h") String periodo,
                                        Principal principal) {
        return stazioneWebService.misure(principal.getName(), id, periodo);
    }

    // POST /api/v1/stazioni/2/misura-ora → bottone "Misura ora".
    // 204 = richiesta messa in coda: la misura NON c'è ancora, arriva quando la stazione si fa sentire (~60 s).
    // 404 = non è tua, 409 = stazione offline o non attiva, 429 = finite le letture di oggi.
    @PostMapping("/api/v1/stazioni/{id}/misura-ora")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void misuraOra(@PathVariable Long id, Principal principal) {
        stazioneWebService.misuraOra(principal.getName(), id);
    }

    // GET /api/v1/stazioni/2/misura-ora → { "rimaste": 4, "limite": 5 }
    // Stesso indirizzo del POST qui sopra: POST chiede una misura, GET dice quante ne restano oggi.
    @GetMapping("/api/v1/stazioni/{id}/misura-ora")
    public LettureForzateDto lettureForzate(@PathVariable Long id, Principal principal) {
        return stazioneWebService.lettureForzate(principal.getName(), id);
    }

    // GET /api/v1/stazioni/2/connessione → { "online": true, "ultimoContatto": "..." }
    // La pagina lo chiede ogni 15 secondi: per questo è un indirizzo a parte, piccolo e veloce,
    // invece di richiedere ogni volta tutto il dettaglio della stazione.
    @GetMapping("/api/v1/stazioni/{id}/connessione")
    public ConnessioneDto connessione(@PathVariable Long id, Principal principal) {
        return stazioneWebService.connessione(principal.getName(), id);
    }

    // GET /api/v1/stazioni/2/richieste-ai → { "rimaste": 2, "limite": 3 }
    // Il contatore accanto al bottone "Chiedi un consiglio" (FE-6).
    @GetMapping("/api/v1/stazioni/{id}/richieste-ai")
    public RichiesteAiDto richiesteAi(@PathVariable Long id, Principal principal) {
        return stazioneWebService.richiesteAi(principal.getName(), id);
    }
}
