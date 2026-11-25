package com.biosynq.backend.service;

import com.biosynq.backend.dto.CartaStazioneDto;
import com.biosynq.backend.entity.Campo;
import com.biosynq.backend.entity.Coltura;
import com.biosynq.backend.entity.Misura;
import com.biosynq.backend.entity.Stazione;
import com.biosynq.backend.entity.StazioneColtura;
import com.biosynq.backend.entity.Utente;
import com.biosynq.backend.repository.CampoRepository;
import com.biosynq.backend.repository.ColturaRepository;
import com.biosynq.backend.repository.MisuraRepository;
import com.biosynq.backend.repository.StazioneColturaRepository;
import com.biosynq.backend.repository.StazioneRepository;
import com.biosynq.backend.repository.UtenteRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;

// Logica delle stazioni vista dal SITO (l'utente loggato che guarda le sue stazioni).
// È separato da StazioneService, che è la parte di Gabri e parla con l'ESP32:
// così lavoriamo su file diversi e non nascono conflitti in Git.
@Service
public class StazioneWebService {

    // Una stazione è offline se non si fa sentire da più di 3 intervalli di misura (decisione D4).
    // Con l'intervallo di default (1 ora) → offline dopo 3 ore di silenzio.
    private static final int INTERVALLI_PER_OFFLINE = 3;

    private final UtenteRepository utenteRepository;
    private final StazioneRepository stazioneRepository;
    private final MisuraRepository misuraRepository;
    private final CampoRepository campoRepository;
    private final StazioneColturaRepository stazioneColturaRepository;
    private final ColturaRepository colturaRepository;

    // Spring passa tutti i repository all'avvio (iniezione delle dipendenze).
    public StazioneWebService(UtenteRepository utenteRepository, StazioneRepository stazioneRepository,
                              MisuraRepository misuraRepository, CampoRepository campoRepository,
                              StazioneColturaRepository stazioneColturaRepository,
                              ColturaRepository colturaRepository) {
        this.utenteRepository = utenteRepository;
        this.stazioneRepository = stazioneRepository;
        this.misuraRepository = misuraRepository;
        this.campoRepository = campoRepository;
        this.stazioneColturaRepository = stazioneColturaRepository;
        this.colturaRepository = colturaRepository;
    }

    // Le carte della Home: tutte le stazioni ATTIVE dell'utente loggato.
    // Le stazioni IN_ATTESA non ci sono: compariranno nella schermata "Aggiungi stazione".
    public List<CartaStazioneDto> carteDellUtente(String email) {

        // 1) Dall'email (presa dal cookie) ricaviamo l'id dell'utente.
        Utente utente = utenteRepository.findByEmail(email)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "utente non trovato"));

        // 2) Solo le SUE stazioni (isolamento tra utenti).
        List<Stazione> stazioni = stazioneRepository
                .findByIdUtenteAndStatoRegistrazioneOrderByIdStazione(utente.getIdUtente(), "ATTIVA");

        // 3) Una carta per ogni stazione.
        List<CartaStazioneDto> carte = new ArrayList<>();
        for (Stazione stazione : stazioni) {
            carte.add(creaCarta(stazione));
        }
        return carte;
    }

    // Costruisce la carta di UNA stazione prendendo i pezzi dalle varie tabelle.
    private CartaStazioneDto creaCarta(Stazione stazione) {
        Long id = stazione.getIdStazione();

        // Ultima misura: orElse(null) = se la scatola è vuota (nessuna misura ancora) metti null.
        Misura ultima = misuraRepository.findFirstByIdStazioneOrderByDataRicezioneDesc(id).orElse(null);

        boolean offline = eOffline(stazione);

        // "Sta piovendo" solo se la stazione è online E nell'ultimo invio il pluviometro ha contato qualcosa.
        // Se è offline, l'ultima misura potrebbe essere di giorni fa: non vuol dire che piove adesso.
        boolean staPiovendo = !offline && ultima != null && ultima.getScatti() > 0;

        return new CartaStazioneDto(
                id,
                stazione.getNome(),
                stazione.getIdCampo(),
                nomeCampo(stazione.getIdCampo()),
                nomiColture(id),
                stazione.getStato(),
                stazione.getCausaStato(),
                offline,
                stazione.getUltimoContatto(),
                pioggiaUltime24h(stazione),
                staPiovendo,
                ultima
        );
    }

    // Offline = nessun contatto (heartbeat o dati) da più di 3 intervalli di misura.
    // Non si salva nel database: si calcola ogni volta, perché una stazione spenta
    // non può mandare niente per dire "sono offline".
    private boolean eOffline(Stazione stazione) {
        if (stazione.getUltimoContatto() == null) {
            return true;   // non si è mai fatta sentire
        }
        // (long) perché 3 × 3.600.000 ms ci sta in un int, ma con intervalli lunghi si rischierebbe di superarne il limite.
        Duration limite = Duration.ofMillis((long) stazione.getIntervalloMisurazioneMs() * INTERVALLI_PER_OFFLINE);

        // Esempio: ultimo contatto 10:00, limite 3 h → offline se adesso è dopo le 13:00.
        return stazione.getUltimoContatto().plus(limite).isBefore(OffsetDateTime.now());
    }

    // mm di pioggia nelle ultime 24 ore = somma degli scatti × mm per scatto della stazione.
    // Es. 2 scatti × 0.2794 = 0.5588 → arrotondato a 0.6 mm (il pluviometro non è più preciso di così).
    private BigDecimal pioggiaUltime24h(Stazione stazione) {
        OffsetDateTime ventiquattroOreFa = OffsetDateTime.now().minusHours(24);
        long scatti = misuraRepository.sommaScattiDopo(stazione.getIdStazione(), ventiquattroOreFa);
        return stazione.getMmPerScatto()
                .multiply(BigDecimal.valueOf(scatti))
                .setScale(1, RoundingMode.HALF_UP);   // 1 cifra dopo la virgola, arrotondando "come a scuola"
    }

    // Il nome del campo, oppure null se la stazione non ne ha uno.
    private String nomeCampo(Long idCampo) {
        if (idCampo == null) {
            return null;
        }
        // .map(Campo::getNomeCampo) = se la scatola contiene un campo, sostituiscilo con il suo nome.
        return campoRepository.findById(idCampo).map(Campo::getNomeCampo).orElse(null);
    }

    // I nomi delle colture della stazione, es. ["Olivo", "Mandorlo"].
    // Due passaggi: prima la tabella ponte (solo gli id), poi la tabella colture (i nomi).
    private List<String> nomiColture(Long idStazione) {
        List<Long> idColture = new ArrayList<>();
        for (StazioneColtura riga : stazioneColturaRepository.findByIdStazione(idStazione)) {
            idColture.add(riga.getIdColtura());
        }

        List<String> nomi = new ArrayList<>();
        // findAllById = SELECT * FROM colture WHERE id_coltura IN (1, 4, ...): una sola query per tutte.
        for (Coltura coltura : colturaRepository.findAllById(idColture)) {
            nomi.add(coltura.getNomeColtura());
        }
        return nomi;
    }
}
