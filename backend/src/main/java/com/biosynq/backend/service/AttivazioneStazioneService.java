package com.biosynq.backend.service;

import com.biosynq.backend.dto.DettaglioStazioneDto;
import com.biosynq.backend.dto.ModificaStazioneDto;
import com.biosynq.backend.dto.StazioneInAttesaDto;
import com.biosynq.backend.entity.Coltura;
import com.biosynq.backend.entity.Stazione;
import com.biosynq.backend.entity.StazioneColtura;
import com.biosynq.backend.entity.Utente;
import com.biosynq.backend.repository.CampoRepository;
import com.biosynq.backend.repository.ColturaRepository;
import com.biosynq.backend.repository.StazioneColturaRepository;
import com.biosynq.backend.repository.StazioneRepository;
import com.biosynq.backend.repository.UtenteRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

// Procedura "Aggiungi stazione": elenca le stazioni registrate dall'ESP32 e ancora IN_ATTESA, e le attiva
// con la configurazione scelta dall'utente.
@Service
public class AttivazioneStazioneService {

    private final UtenteRepository utenteRepository;
    private final StazioneRepository stazioneRepository;
    private final CampoRepository campoRepository;
    private final ColturaRepository colturaRepository;
    private final StazioneColturaRepository stazioneColturaRepository;
    private final StazioneWebService stazioneWebService;   // limite del piano e dettaglio della stazione

    public AttivazioneStazioneService(UtenteRepository utenteRepository, StazioneRepository stazioneRepository,
                                      CampoRepository campoRepository, ColturaRepository colturaRepository,
                                      StazioneColturaRepository stazioneColturaRepository,
                                      StazioneWebService stazioneWebService) {
        this.utenteRepository = utenteRepository;
        this.stazioneRepository = stazioneRepository;
        this.campoRepository = campoRepository;
        this.colturaRepository = colturaRepository;
        this.stazioneColturaRepository = stazioneColturaRepository;
        this.stazioneWebService = stazioneWebService;
    }

    // Restituisce le stazioni dell'utente in attesa di attivazione.
    // La pagina del sito la richiama ogni pochi secondi finché la lista non è più vuota.
    public List<StazioneInAttesaDto> inAttesa(String email) {

        Utente utente = utenteRepository.findByEmail(email)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "utente non trovato"));

        // Il filtro sull'utente impedisce di vedere le stazioni degli altri
        List<Stazione> stazioni = stazioneRepository
                .findByIdUtenteAndStatoRegistrazioneOrderByIdStazione(utente.getIdUtente(), "IN_ATTESA");

        List<StazioneInAttesaDto> risultato = new ArrayList<>();
        for (Stazione stazione : stazioni) {
            risultato.add(new StazioneInAttesaDto(
                    stazione.getIdStazione(),
                    stazione.getMac(),
                    stazione.getFirmwareVersion(),
                    stazione.getUltimoContatto(),
                    stazione.getUltimoRssi()
            ));
        }
        return risultato;
    }

    // Attiva una stazione IN_ATTESA con nome, campo, colture e posizione scelti dall'utente.
    // Dal successivo heartbeat l'ESP32 riceve attivo = true e inizia a inviare misure.
    // @Transactional: in caso di errore la stazione resta IN_ATTESA, senza configurazioni parziali.
    @Transactional
    public DettaglioStazioneDto attiva(String email, Long idStazione, ModificaStazioneDto dati) {

        // 404 anche se la stazione è di un altro utente, per non rivelarne l'esistenza
        Utente utente = utenteRepository.findByEmail(email)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "utente non trovato"));
        Stazione stazione = stazioneRepository.findByIdStazioneAndIdUtente(idStazione, utente.getIdUtente())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "stazione non trovata"));

        // 409 se è già stata attivata (es. doppio clic)
        if (!"IN_ATTESA".equals(stazione.getStatoRegistrazione())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "la stazione non è in attesa di attivazione");
        }

        // Limite del piano: Free = 1 stazione, Pro = 10. Se superato risponde 403
        stazioneWebService.controllaLimiteStazioni(utente.getIdUtente());

        // Il database non controlla di chi è il campo: va verificato qui
        campoRepository.findByIdCampoAndIdUtente(dati.idCampo(), utente.getIdUtente())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "campo non valido"));

        // Il Set elimina i doppioni. Se le colture trovate sono meno degli id richiesti, qualche id non esiste
        Set<Long> idColture = new HashSet<>(dati.idColture());
        List<Coltura> colture = colturaRepository.findAllById(idColture);
        if (colture.size() != idColture.size()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "coltura non valida");
        }

        // Latitudine e longitudine devono essere presenti entrambe o mancare entrambe
        if ((dati.latitudine() == null) != (dati.longitudine() == null)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "posizione incompleta");
        }

        stazione.setNome(dati.nome().trim());
        stazione.setIdCampo(dati.idCampo());
        stazione.setLatitudine(dati.latitudine());
        stazione.setLongitudine(dati.longitudine());
        stazione.setStatoRegistrazione("ATTIVA");

        // Richiede subito la prima misura, senza aspettare l'intervallo normale (1 ora)
        stazione.setLetturaForzataRichiesta(true);

        stazioneRepository.save(stazione);

        for (Long idColtura : idColture) {
            stazioneColturaRepository.save(new StazioneColtura(idStazione, idColtura));
        }

        // Stessa risposta di GET /api/v1/stazioni/{id}
        return stazioneWebService.dettaglio(email, idStazione);
    }
}
