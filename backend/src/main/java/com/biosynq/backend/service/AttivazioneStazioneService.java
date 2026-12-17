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

// Procedura "Aggiungi stazione" vista dal SITO: dopo che l'ESP32 si è registrato (StazioneService.registra),
// la stazione è IN_ATTESA; qui il sito la trova (inAttesa) e, più avanti, la attiva.
// Classe separata da StazioneWebService (di Francesco) per non modificare il suo file.
@Service
public class AttivazioneStazioneService {

    private final UtenteRepository utenteRepository;
    private final StazioneRepository stazioneRepository;
    private final CampoRepository campoRepository;                     // il campo scelto è dell'utente?
    private final ColturaRepository colturaRepository;                 // le colture scelte esistono?
    private final StazioneColturaRepository stazioneColturaRepository; // righe della tabella ponte stazioni_colture
    private final StazioneWebService stazioneWebService;               // di Francesco: lo USIAMO (non lo modifichiamo)
                                                                       // solo per costruire la risposta

    // Iniezione delle dipendenze dal costruttore (come in StazioneService): Spring passa tutto all'avvio.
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

    // Le stazioni dell'utente loggato registrate dall'ESP32 ma non ancora attivate.
    // La pagina "Aggiungi stazione" la chiama ogni pochi secondi (polling): lista vuota = "ancora niente, aspetta".
    // L'email arriva dal controller, che la prende dal cookie di sessione (mai dal browser: non sarebbe affidabile).
    public List<StazioneInAttesaDto> inAttesa(String email) {

        // 1) Dall'email all'utente. Se non esiste (caso quasi impossibile: è loggato) → 404.
        Utente utente = utenteRepository.findByEmail(email)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "utente non trovato"));

        // 2) Solo le SUE stazioni IN_ATTESA, dalla più vecchia alla più nuova.
        //    SELECT * FROM stazioni WHERE id_utente = ? AND stato_registrazione = 'IN_ATTESA' ORDER BY id_stazione
        //    Query già esistente (la usa la Home con "ATTIVA"): filtrando per id_utente, nessuno vede le stazioni altrui.
        List<Stazione> stazioni = stazioneRepository
                .findByIdUtenteAndStatoRegistrazioneOrderByIdStazione(utente.getIdUtente(), "IN_ATTESA");

        // 3) Ogni entity Stazione → un DTO con i soli campi da mostrare (niente token_hash).
        //    I valori vanno nello STESSO ordine dei campi del record StazioneInAttesaDto.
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
        return risultato;   // nessuna stazione → lista vuota [], mai null
    }

    // Attivazione di una stazione IN_ATTESA: l'utente sceglie nome, campo, colture (e posizione)
    // e la stazione diventa ATTIVA. Al prossimo heartbeat l'ESP32 riceve attivo=true e inizia a misurare.
    // Il JSON in entrata è lo stesso della modifica (ModificaStazioneDto di Francesco), già controllato da @Valid.
    // @Transactional = tutto o niente: se fallisce a metà (es. dopo aver salvato una coltura)
    // la stazione resta IN_ATTESA come prima, invece che mezza configurata.
    @Transactional
    public DettaglioStazioneDto attiva(String email, Long idStazione, ModificaStazioneDto dati) {

        // 1) La stazione deve essere dell'utente loggato. Altrimenti 404 (non 403: chi prova id a caso
        //    non deve capire se la stazione esiste ed è di un altro, stessa scelta di Francesco).
        Utente utente = utenteRepository.findByEmail(email)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "utente non trovato"));
        Stazione stazione = stazioneRepository.findByIdStazioneAndIdUtente(idStazione, utente.getIdUtente())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "stazione non trovata"));

        // 2) Si attiva solo una stazione IN_ATTESA. Già ATTIVA (es. doppio clic) o DISATTIVA → 409 Conflict:
        //    la richiesta è giusta nella forma ma non va bene per lo stato attuale della stazione.
        if (!"IN_ATTESA".equals(stazione.getStatoRegistrazione())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "la stazione non è in attesa di attivazione");
        }

        // 2-bis) Limite del piano (aggiunto da Francesco, 16/12): Free = 1 stazione, Pro = 10 → altrimenti 403.
        stazioneWebService.controllaLimiteStazioni(utente.getIdUtente());

        // 3) Il campo deve essere dell'utente: altrimenti potrebbe mettere la sua stazione nel campo di un altro.
        //    Il DB controlla solo che ATTIVA abbia un id_campo, non di CHI sia: lo controlliamo noi (decisione 17/11).
        campoRepository.findByIdCampoAndIdUtente(dati.idCampo(), utente.getIdUtente())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "campo non valido"));

        // 4) Le colture devono esistere tutte. Set = niente doppioni: [1, 1, 4] → {1, 4}.
        //    findAllById restituisce solo quelle che trova: se sono meno degli id, qualche id era inventato.
        Set<Long> idColture = new HashSet<>(dati.idColture());
        List<Coltura> colture = colturaRepository.findAllById(idColture);
        if (colture.size() != idColture.size()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "coltura non valida");
        }

        // 5) Posizione: o tutte e due le coordinate o nessuna (mezzo punto sulla mappa non ha senso).
        if ((dati.latitudine() == null) != (dati.longitudine() == null)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "posizione incompleta");
        }

        // 6) Configurazione scelta dall'utente.
        stazione.setNome(dati.nome().trim());          // trim: toglie gli spazi all'inizio e alla fine
        stazione.setIdCampo(dati.idCampo());
        stazione.setLatitudine(dati.latitudine());
        stazione.setLongitudine(dati.longitudine());

        // 7) Il passaggio vero e proprio: da qui heartbeat e dati la trattano come attiva
        //    (attivo=true nella risposta, misure salvate). Il CHECK del DB "ATTIVA richiede id_campo"
        //    è rispettato perché il campo l'abbiamo impostato al punto 6, prima del save.
        stazione.setStatoRegistrazione("ATTIVA");

        // 8) Prima misura subito (deciso il 14/12): stesso comando di "Misura ora". Al prossimo heartbeat
        //    (entro ~60 s) aggiornaContattoERispondi manda forza_lettura=true e lo spegne.
        //    Senza questa riga la prima misura arriverebbe solo al normale intervallo (fino a 1 ora).
        stazione.setLetturaForzataRichiesta(true);

        // UPDATE della stazione (ha già un id → save fa UPDATE, non INSERT).
        stazioneRepository.save(stazione);

        // 9) Colture: una riga nella tabella ponte per ognuna. Una stazione IN_ATTESA non ne ha ancora,
        //    quindi basta aggiungere (non serve il confronto vecchie/nuove che fa la modifica).
        for (Long idColtura : idColture) {
            stazioneColturaRepository.save(new StazioneColtura(idStazione, idColtura));
        }

        // 10) Risposta: la pagina della stazione appena attivata, nella stessa forma di GET /api/v1/stazioni/{id}
        //     e del PUT di modifica. La costruisce il metodo pubblico di Francesco: niente codice copiato.
        //     Stato SCONOSCIUTO e colture "nessuna misura ricevuta" finché non arriva la prima misura.
        return stazioneWebService.dettaglio(email, idStazione);
    }
}
