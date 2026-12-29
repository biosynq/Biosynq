package com.biosynq.backend.service;

import com.biosynq.backend.dto.RichiestaStazioneDto;
import com.biosynq.backend.dto.RispostaComandiDto;
import com.biosynq.backend.dto.RispostaRegistrazioneDto;
import com.biosynq.backend.entity.Coltura;
import com.biosynq.backend.entity.Misura;
import com.biosynq.backend.entity.Stazione;
import com.biosynq.backend.entity.StazioneColtura;
import com.biosynq.backend.entity.Utente;
import com.biosynq.backend.repository.ColturaRepository;
import com.biosynq.backend.repository.MisuraRepository;
import com.biosynq.backend.repository.StazioneColturaRepository;
import com.biosynq.backend.repository.StazioneRepository;
import com.biosynq.backend.repository.UtenteRepository;
import com.biosynq.backend.util.TokenUtil;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;

// Gestione dei pacchetti inviati dalle stazioni ESP32: registrazione, heartbeat e dati.
@Service
public class StazioneService {

    private final StazioneRepository stazioneRepository;
    private final UtenteRepository utenteRepository;
    private final MisuraRepository misuraRepository;

    // Servizio AI per generare suggerimenti automatici quando una misura è critica (GIALLO / ROSSO).
    private final SuggerimentoService suggerimentoService;

    private final StazioneColturaRepository stazioneColturaRepository;
    private final ColturaRepository colturaRepository;

    // Calcola il colore della stazione (VERDE / GIALLO / ROSSO / SCONOSCIUTO)
    private final StatoService statoService;

    // Aggiornamento a distanza del firmware
    private final FirmwareService firmwareService;

    private static final Logger log = LoggerFactory.getLogger(StazioneService.class);

    // Sei coppie esadecimali separate da due punti, come nel CHECK del database
    private static final Pattern MAC_VALIDO = Pattern.compile("([0-9A-F]{2}:){5}[0-9A-F]{2}");

    // Valori di mm_per_scatto accettati dal database
    private static final BigDecimal MM_SCATTO_MIN = new BigDecimal("0.01"), MM_SCATTO_MAX = new BigDecimal("5");

    // L'ora di una misura è credibile se è al massimo 5 minuti nel futuro e non ha più di 90 giorni
    // (senza rete la stazione conserva circa 83 giorni di misure)
    private static final Duration FUTURO_MAX = Duration.ofMinutes(5), PASSATO_MAX = Duration.ofDays(90);

    // ===== Limiti dei sensori (requisito BE-2) =====
    // Sono limiti fisici, non agronomici: un valore fuori intervallo è un errore di lettura e si salva come NULL.
    private static final double TEMP_ARIA_MIN = -40, TEMP_ARIA_MAX = 60;     // °C
    private static final double UMIDITA_MIN = 0, UMIDITA_MAX = 100;          // %, aria e suolo
    private static final double TEMP_SUOLO_MIN = -40, TEMP_SUOLO_MAX = 80;   // °C
    private static final int EC_MIN = 0, EC_MAX = 20000;                     // µS/cm
    private static final double PH_MIN = 0, PH_MAX = 14;
    private static final int NPK_MIN = 0, NPK_MAX = 1999;                    // mg/kg

    public StazioneService(StazioneRepository stazioneRepository, UtenteRepository utenteRepository,
                           MisuraRepository misuraRepository, SuggerimentoService suggerimentoService,
                           StazioneColturaRepository stazioneColturaRepository,
                           ColturaRepository colturaRepository, StatoService statoService,
                           FirmwareService firmwareService) {
        this.stazioneRepository = stazioneRepository;
        this.utenteRepository = utenteRepository;
        this.misuraRepository = misuraRepository;
        this.suggerimentoService = suggerimentoService;
        this.stazioneColturaRepository = stazioneColturaRepository;
        this.colturaRepository = colturaRepository;
        this.statoService = statoService;
        this.firmwareService = firmwareService;
    }

    // Registra una stazione e restituisce id e token, oppure lancia un errore HTTP se la richiesta non è valida.
    @Transactional
    public RispostaRegistrazioneDto registra(RichiestaStazioneDto richiesta) {

        if (richiesta.getMac() == null || richiesta.getApiKey() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "mac e api_key sono obbligatori");
        }

        // Il database accetta solo MAC in maiuscolo
        String mac = richiesta.getMac().toUpperCase();
        if (!MAC_VALIDO.matcher(mac).matches()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "mac non valido");
        }

        // L'api_key indica a quale utente appartiene la stazione
        Optional<Utente> utenteTrovato = utenteRepository.findByChiaveUtenteStazioni(richiesta.getApiKey());
        if (utenteTrovato.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "api_key non valida");
        }
        Utente utente = utenteTrovato.get();

        Optional<Stazione> stazioneTrovata = stazioneRepository.findByMac(mac);
        Stazione stazione;
        if (stazioneTrovata.isPresent()) {
            // Scheda già registrata: si riusa la stessa riga, quindi lo stesso id
            stazione = stazioneTrovata.get();

            // Il MAC non è un segreto: senza questo controllo si potrebbe registrare a proprio nome la stazione di un altro
            if (!stazione.getIdUtente().equals(utente.getIdUtente())) {
                throw new ResponseStatusException(HttpStatus.FORBIDDEN, "stazione registrata da un altro utente");
            }
        } else {
            // Prima registrazione: stato IN_ATTESA e intervalli di default sono impostati dall'entity
            stazione = new Stazione();
            stazione.setMac(mac);
            stazione.setIdUtente(utente.getIdUtente());
        }

        stazione.setFirmwareVersion(accorcia(richiesta.getFirmwareVersion()));

        // Se la taratura manca o non è valida resta quella già presente
        BigDecimal mm = richiesta.getMmPerScatto();
        if (mm != null && mm.compareTo(MM_SCATTO_MIN) >= 0 && mm.compareTo(MM_SCATTO_MAX) <= 0) {
            stazione.setMmPerScatto(mm);
        }

        // Ogni registrazione genera un token nuovo e invalida il precedente. Nel database si salva solo l'hash
        String token = TokenUtil.generaToken();
        stazione.setTokenHash(TokenUtil.hash(token));

        Stazione salvata = stazioneRepository.save(stazione);

        return new RispostaRegistrazioneDto(salvata.getIdStazione(), token);
    }

    // Gestisce l'heartbeat: aggiorna i dati di contatto e restituisce i comandi per la stazione.
    // Se la stazione non è riconosciuta la risposta contiene solo registrazione_richiesta (il controller risponde 401).
    // @Transactional mantiene il blocco sulla riga, preso da verificaStazione, fino alla fine del metodo.
    @Transactional
    public RispostaComandiDto heartbeat(RichiestaStazioneDto richiesta) {

        Optional<Stazione> stazioneTrovata = verificaStazione(richiesta);
        if (stazioneTrovata.isEmpty()) {
            RispostaComandiDto risposta = new RispostaComandiDto();
            risposta.setRegistrazioneRichiesta(true);
            return risposta;
        }

        annotaRiavvio(stazioneTrovata.get(), richiesta);

        return aggiornaContattoERispondi(stazioneTrovata.get(), richiesta);
    }

    // Gestisce i dati: salva la misura e restituisce gli stessi comandi dell'heartbeat.
    // @Transactional: misura e stazione si salvano insieme. In caso di errore si annulla tutto e la stazione ritenta l'invio.
    @Transactional
    public RispostaComandiDto dati(RichiestaStazioneDto richiesta) {

        Optional<Stazione> stazioneTrovata = verificaStazione(richiesta);
        if (stazioneTrovata.isEmpty()) {
            RispostaComandiDto risposta = new RispostaComandiDto();
            risposta.setRegistrazioneRichiesta(true);
            return risposta;
        }
        Stazione stazione = stazioneTrovata.get();

        OffsetDateTime oraMisura = oraDellaMisura(richiesta.getTsMisura());

        // Se la conferma del server si perde, la stazione invia di nuovo la stessa misura:
        // non va salvata due volte, altrimenti la pioggia verrebbe contata doppia
        boolean doppione = richiesta.getTsMisura() != null
                && misuraRepository.existsByIdStazioneAndDataRicezione(stazione.getIdStazione(), oraMisura);

        // Le misure di una stazione non ancora attivata vengono ignorate
        if ("ATTIVA".equals(stazione.getStatoRegistrazione()) && !doppione) {

            Misura misura = new Misura();
            misura.setIdStazione(stazione.getIdStazione());
            misura.setDataRicezione(oraMisura);

            // I valori fuori dai limiti del sensore diventano NULL
            misura.setTemperaturaAria(entroLimiti(richiesta.getTempAria(), TEMP_ARIA_MIN, TEMP_ARIA_MAX));
            misura.setUmiditaAria(entroLimiti(richiesta.getUmidAria(), UMIDITA_MIN, UMIDITA_MAX));
            misura.setTemperaturaSuolo(entroLimiti(richiesta.getTempSuolo(), TEMP_SUOLO_MIN, TEMP_SUOLO_MAX));
            misura.setUmiditaSuolo(entroLimiti(richiesta.getUmidSuolo(), UMIDITA_MIN, UMIDITA_MAX));
            misura.setEcSuolo(entroLimiti(richiesta.getEcSuolo(), EC_MIN, EC_MAX));
            misura.setPhSuolo(entroLimiti(richiesta.getPhSuolo(), PH_MIN, PH_MAX));
            misura.setAzoto(entroLimiti(richiesta.getAzoto(), NPK_MIN, NPK_MAX));
            misura.setFosforo(entroLimiti(richiesta.getFosforo(), NPK_MIN, NPK_MAX));
            misura.setPotassio(entroLimiti(richiesta.getPotassio(), NPK_MIN, NPK_MAX));

            // Scatti dall'invio precedente: i mm di pioggia si ricavano moltiplicando per mm_per_scatto
            Integer scatti = richiesta.getScatti();
            if (scatti == null || scatti < 0) {
                scatti = 0;
            }
            misura.setScatti(scatti);

            // Colonne NOT NULL: un campo assente viene salvato come false
            misura.setDhtOk(Boolean.TRUE.equals(richiesta.getDhtOk()));
            misura.setNpkOk(Boolean.TRUE.equals(richiesta.getNpkOk()));
            misura.setForzata(Boolean.TRUE.equals(richiesta.getForzata()));

            misura.setRssi(richiesta.getRssi());
            misura.setUptimeS(richiesta.getUptimeS());

            misuraRepository.save(misura);

            // Una misura vecchia, consegnata in ritardo, non deve cambiare lo stato attuale né avviare un'analisi AI
            Duration eta = Duration.between(oraMisura, OffsetDateTime.now());
            boolean recente = eta.toMillis() <= 2L * stazione.getIntervalloMisurazioneMs();
            if (recente) {
                StatoService.RisultatoStato r = statoService.statoStazione(misura, coltureDellaStazione(stazione.getIdStazione()));
                stazione.setStato(r.stato());
                stazione.setCausaStato(r.causa());
            }

            // Analisi automatica della misura appena salvata: se qualche valore è critico (GIALLO / ROSSO)
            // logica nel servizio SuggerimentoService.
            if (recente) {
                suggerimentoService.analisiAutomatica(stazione, misura);
            }
        }

        // Salva anche lo stato appena calcolato
        return aggiornaContattoERispondi(stazione, richiesta);
    }

    // Parte comune a heartbeat e dati: aggiorna i dati di contatto, prepara i comandi e salva la stazione.
    private RispostaComandiDto aggiornaContattoERispondi(Stazione stazione, RichiestaStazioneDto richiesta) {

        RispostaComandiDto risposta = new RispostaComandiDto();

        // Si usa l'ora del server: l'orologio della stazione potrebbe essere sbagliato
        stazione.setUltimoContatto(OffsetDateTime.now());

        // Un campo assente nel pacchetto non deve cancellare l'ultimo valore ricevuto
        if (richiesta.getRssi() != null) {
            stazione.setUltimoRssi(richiesta.getRssi());
        }
        if (richiesta.getUptimeS() != null) {
            stazione.setUltimoUptimeS(richiesta.getUptimeS());
        }
        if (richiesta.getFirmwareVersion() != null) {
            stazione.setFirmwareVersion(accorcia(richiesta.getFirmwareVersion()));
        }

        // La stazione regola il proprio orologio su quello del server
        risposta.setOra(Instant.now().getEpochSecond());

        // Se è disponibile un firmware più recente aggiunge i campi agg_... alla risposta
        firmwareService.proponi(stazione.getIdStazione(), richiesta.getFirmwareVersion(), risposta);

        // Una stazione IN_ATTESA o DISATTIVA continua con gli heartbeat ma non invia misure
        boolean attiva = "ATTIVA".equals(stazione.getStatoRegistrazione());
        risposta.setAttivo(attiva);

        // Inviati sempre, così una modifica degli intervalli arriva alla stazione al primo contatto
        risposta.setIntervalloMs(stazione.getIntervalloMisurazioneMs());
        risposta.setHeartbeatMs(stazione.getIntervalloHeartbeatMs());

        // "Misura ora": il comando si invia una volta sola e poi si azzera.
        // Se la stazione non è attiva la richiesta resta in sospeso
        if (attiva && Boolean.TRUE.equals(stazione.getLetturaForzataRichiesta())) {
            risposta.setForzaLettura(true);
            stazione.setLetturaForzataRichiesta(false);
        }

        stazioneRepository.save(stazione);

        return risposta;
    }

    // Restituisce l'ora dichiarata dalla stazione se è credibile, altrimenti quella del server.
    // Esempio: 1790000000 → 2026-09-21T14:13:20Z
    private OffsetDateTime oraDellaMisura(Long tsMisura) {
        OffsetDateTime adesso = OffsetDateTime.now();
        // Il confronto è sui secondi: un valore fuori scala farebbe fallire la conversione in data
        long secondi = adesso.toEpochSecond();
        if (tsMisura == null || tsMisura > secondi + FUTURO_MAX.toSeconds() || tsMisura < secondi - PASSATO_MAX.toSeconds()) {
            return adesso;
        }
        return OffsetDateTime.ofInstant(Instant.ofEpochSecond(tsMisura), ZoneOffset.UTC);
    }

    // Se l'uptime è diminuito la scheda si è riavviata: il motivo viene scritto nel log, per la diagnosi a distanza.
    private void annotaRiavvio(Stazione stazione, RichiestaStazioneDto richiesta) {
        Long prima = stazione.getUltimoUptimeS(), adesso = richiesta.getUptimeS();
        if (prima == null || adesso == null || adesso >= prima) {
            return;
        }
        // Si tengono solo le lettere, per evitare che un testo esterno inserisca righe false nel log
        String causa = richiesta.getCausaRiavvio() == null ? "sconosciuta" : richiesta.getCausaRiavvio().replaceAll("[^a-z]", "");
        log.warn("Stazione {} riavviata (causa: {}, era accesa da {} s, memoria minima {} byte, misure in attesa {})",
                stazione.getIdStazione(), causa, prima, richiesta.getMemoriaMinima(), richiesta.getMisureInAttesa());
    }

    // Limita a 50 caratteri la versione del firmware ricevuta.
    private String accorcia(String testo) {
        return testo == null || testo.length() <= 50 ? testo : testo.substring(0, 50);
    }

    // Restituisce il valore se rientra nei limiti, altrimenti null. Esempi per il pH: 6.8 → 6.8, 17.3 → null
    private Double entroLimiti(Double valore, double min, double max) {
        if (valore == null) {
            return null;
        }
        // NaN supererebbe i confronti con min e max, quindi va escluso a parte
        if (!Double.isFinite(valore) || valore < min || valore > max) {
            return null;
        }
        return valore;
    }

    // Versione per i valori interi (EC, azoto, fosforo, potassio).
    private Integer entroLimiti(Integer valore, int min, int max) {
        if (valore == null || valore < min || valore > max) {
            return null;
        }
        return valore;
    }

    // Restituisce le colture associate a una stazione, con le relative soglie.
    private List<Coltura> coltureDellaStazione(Long idStazione) {

        List<Long> idColture = new ArrayList<>();
        for (StazioneColtura riga : stazioneColturaRepository.findByIdStazione(idStazione)) {
            idColture.add(riga.getIdColtura());
        }

        // Una sola query per tutte le colture: SELECT * FROM colture WHERE id_coltura IN (...)
        return colturaRepository.findAllById(idColture);
    }

    // Verifica le credenziali di una stazione che chiede di scaricare il firmware.
    @Transactional
    public boolean riconosciuta(RichiestaStazioneDto richiesta) {
        return verificaStazione(richiesta).isPresent();
    }

    // Autentica la stazione: id, MAC e token devono corrispondere a quelli salvati.
    // Restituisce un Optional vuoto se anche uno solo non corrisponde.
    private Optional<Stazione> verificaStazione(RichiestaStazioneDto richiesta) {

        if (richiesta.getIdStazione() == null || richiesta.getMac() == null || richiesta.getToken() == null) {
            return Optional.empty();
        }

        // La riga resta bloccata fino al termine della transazione (vedi StazioneRepository)
        Optional<Stazione> stazioneTrovata = stazioneRepository.trovaEBlocca(richiesta.getIdStazione());
        if (stazioneTrovata.isEmpty()) {
            return Optional.empty();
        }
        Stazione stazione = stazioneTrovata.get();

        if (!stazione.getMac().equalsIgnoreCase(richiesta.getMac())) {
            return Optional.empty();
        }

        // Nel database c'è solo l'hash del token: si confronta con l'hash di quello ricevuto
        String hashRicevuto = TokenUtil.hash(richiesta.getToken());
        if (!hashRicevuto.equals(stazione.getTokenHash())) {
            return Optional.empty();   // token errato o sostituito da una nuova registrazione
        }

        return Optional.of(stazione);
    }
}
