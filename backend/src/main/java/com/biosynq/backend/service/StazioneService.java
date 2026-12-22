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
import org.springframework.transaction.annotation.Transactional;  // "Tutto o niente" sulle scritture nel DB.
import org.springframework.web.server.ResponseStatusException;  // Eccezione che Spring trasforma direttamente in una risposta HTTP con quel codice.

import java.math.BigDecimal;
import java.time.Duration;        // Una durata (es. 90 giorni).
import java.time.Instant;         // Un istante preciso, si converte da e verso i secondi Unix.
import java.time.ZoneOffset;
import java.time.OffsetDateTime;  // Data + ora + fuso orario: stesso tipo della colonna "ultimo_contatto" (timestamptz).
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;   // Regola per controllare come è scritto un testo.

// Logica dei pacchetti che arrivano dalle stazioni ESP32 (registrazione, heartbeat, dati).
// Il controller riceverà il JSON e passerà qui il DTO: tutte le decisioni
// (chi è la stazione, il token è giusto?, cosa rispondere) si prendono in questa classe.
@Service
public class StazioneService {

    // Tabella "stazioni": cercare una stazione per MAC, crearla, aggiornarla.
    private final StazioneRepository stazioneRepository;

    // Tabella "utenti": capire a quale utente appartiene la stazione tramite l'api_key.
    private final UtenteRepository utenteRepository;

    // Tabella "misure": una riga per ogni pacchetto "dati" ricevuto.
    private final MisuraRepository misuraRepository;

    // Servizio AI per generare suggerimenti automatici quando una misura è critica (GIALLO / ROSSO).
    private final SuggerimentoService suggerimentoService;

    // Tabella ponte "stazioni_colture": quali colture sono associate a una stazione (solo gli id).
    private final StazioneColturaRepository stazioneColturaRepository;

    // Tabella "colture": nome e soglie (umidità, pH, temperatura, gelo) di ogni coltura.
    private final ColturaRepository colturaRepository;

    // Calcolo del colore della stazione (VERDE / GIALLO / ROSSO / SCONOSCIUTO), scritto da Francesco.
    private final StatoService statoService;

    // Aggiornamento a distanza del firmware: dice se per una stazione c'è una versione nuova.
    private final FirmwareService firmwareService;

    // Il "diario" del server: le righe si leggono nella pagina Logs di Render.
    private static final Logger log = LoggerFactory.getLogger(StazioneService.class);

    // Un MAC scritto bene: sei coppie esadecimali separate da due punti (la stessa regola del CHECK nel DB).
    private static final Pattern MAC_VALIDO = Pattern.compile("([0-9A-F]{2}:){5}[0-9A-F]{2}");

    // Taratura del pluviometro accettata dal DB (CHECK su mm_per_scatto).
    private static final BigDecimal MM_SCATTO_MIN = new BigDecimal("0.01"), MM_SCATTO_MAX = new BigDecimal("5");

    // L'ora di una misura è credibile se non è nel futuro (5 minuti di tolleranza) e non ha più di 90 giorni:
    // senza rete la stazione ne conserva circa 83 giorni.
    private static final Duration FUTURO_MAX = Duration.ofMinutes(5), PASSATO_MAX = Duration.ofDays(90);

    // ===== Limiti BE-2: un valore fuori da questi intervalli è un errore del sensore =====
    // Sono i limiti FISICI di misura dei sensori, non quelli agronomici (quelli stanno nella tabella colture).
    // Un valore fuori limite si salva come NULL: la riga della misura si salva comunque.
    // static final = costanti: un solo valore per tutta la classe, non modificabile.
    private static final double TEMP_ARIA_MIN = -40, TEMP_ARIA_MAX = 60;     // °C: anche una gelata vera è dentro
    private static final double UMIDITA_MIN = 0, UMIDITA_MAX = 100;          // %: vale per aria e suolo
    private static final double TEMP_SUOLO_MIN = -40, TEMP_SUOLO_MAX = 80;   // °C: range della sonda 7-in-1
    private static final int EC_MIN = 0, EC_MAX = 20000;                     // µS/cm: range della sonda
    private static final double PH_MIN = 0, PH_MAX = 14;                     // scala del pH
    private static final int NPK_MIN = 0, NPK_MAX = 1999;                    // mg/kg: azoto, fosforo, potassio

    // Iniezione delle dipendenze tramite costruttore: all'avvio Spring crea
    // i repository e li passa qui. Noi non scriviamo mai "new StazioneService(...)".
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

    // Gestisce il pacchetto "registrazione" dell'ESP32.
    // Restituisce id + token da rimandare alla stazione, oppure lancia un errore HTTP.
    // @Transactional: tutte le letture e scritture sul DB insieme, "tutto o niente".
    @Transactional
    public RispostaRegistrazioneDto registra(RichiestaStazioneDto richiesta) {

        // 1) Controllo dei campi obbligatori: senza MAC o senza api_key non possiamo fare nulla.
        //    400 Bad Request = "il pacchetto che mi hai mandato è incompleto".
        if (richiesta.getMac() == null || richiesta.getApiKey() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "mac e api_key sono obbligatori");
        }

        // Il DB accetta solo MAC in maiuscolo (CHECK con regex): lo normalizziamo qui,
        // così "aa:bb:..." e "AA:BB:..." sono riconosciuti come la stessa scheda.
        String mac = richiesta.getMac().toUpperCase();
        // Un MAC scritto male verrebbe rifiutato dal DB con un errore 500: meglio un 400 che spiega il motivo.
        if (!MAC_VALIDO.matcher(mac).matches()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "mac non valido");
        }

        //l'Optional genera una scatola vuote che se non riempita permette di lanciare un eccezzione
        // 2) A quale utente appartiene la stazione? Lo dice l'api_key.
        Optional<Utente> utenteTrovato = utenteRepository.findByChiaveUtenteStazioni(richiesta.getApiKey());
        if (utenteTrovato.isEmpty()) {
            // Nessun utente con quella chiave: chiave sbagliata → 403 Forbidden.
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "api_key non valida");
        }
        Utente utente = utenteTrovato.get();  // Qui siamo sicuri che c'è: l'if sopra ha già escluso il caso vuoto.

        // 3) La scheda si era già registrata in passato? Si cerca per MAC.
        Optional<Stazione> stazioneTrovata = stazioneRepository.findByMac(mac);
        Stazione stazione;
        if (stazioneTrovata.isPresent()) {
            // Sì: riusiamo la stessa riga, quindi lo STESSO id_stazione (regola del protocollo).
            stazione = stazioneTrovata.get();

            // C13: la stazione esiste ma appartiene a un ALTRO utente → 403 Forbidden, niente token.
            // Senza questo controllo chi conosce il MAC di una scheda altrui (il MAC non è un segreto: viaggia in chiaro sulla rete Wi-Fi)
            // potrebbe registrarla con la propria api_key, ricevere un token valido e "rubarla".
            // Long.equals e non "==": con gli oggetti Long "==" confronta gli indirizzi in memoria, non i numeri.
            if (!stazione.getIdUtente().equals(utente.getIdUtente())) {
                throw new ResponseStatusException(HttpStatus.FORBIDDEN, "stazione registrata da un altro utente");
            }
        } else {
            // No: prima registrazione di questa scheda → nuova riga.
            // stato_registrazione parte da IN_ATTESA e gli intervalli da 1 h / 60 s (default dell'entity).
            stazione = new Stazione();
            stazione.setMac(mac);
            stazione.setIdUtente(utente.getIdUtente());
        }

        // Valori che la stazione ci comunica a ogni registrazione: li aggiorniamo sempre
        // (es. dopo un aggiornamento del firmware la versione cambia).
        stazione.setFirmwareVersion(accorcia(richiesta.getFirmwareVersion()));
        BigDecimal mm = richiesta.getMmPerScatto();
        if (mm != null && mm.compareTo(MM_SCATTO_MIN) >= 0 && mm.compareTo(MM_SCATTO_MAX) <= 0) {
            // Se manca o è impossibile teniamo il valore già presente (o il default 0.2794).
            // compareTo e non "<": BigDecimal è un oggetto, i simboli < e > funzionano solo coi numeri semplici.
            stazione.setMmPerScatto(mm);
        }

        // 4) Token nuovo a ogni registrazione: quello vecchio smette di valere
        //    perché nel DB sovrascriviamo il suo hash.
        String token = TokenUtil.generaToken();          // Token in chiaro: va SOLO alla stazione.
        stazione.setTokenHash(TokenUtil.hash(token));    // Nel DB salviamo solo l'impronta SHA-256.

        // 5) Salvataggio: INSERT se la stazione è nuova, UPDATE se esisteva già.
        //    save() restituisce la stazione salvata, con l'id generato dal DB.
        Stazione salvata = stazioneRepository.save(stazione);

        // 6) Risposta per l'ESP32: {"id_stazione": N, "token": "..."}
        return new RispostaRegistrazioneDto(salvata.getIdStazione(), token);
    }

    // Gestisce il pacchetto "heartbeat" ("sono viva") dell'ESP32.
    // Aggiorna i dati di contatto della stazione e restituisce gli ordini per lei.
    // Se la stazione non è riconosciuta la risposta contiene SOLO registrazione_richiesta = true:
    // sarà il controller a vedere quel campo e a mettere il codice HTTP 401.
    // @Transactional: serve al lucchetto di verificaStazione, che vale fino alla fine del metodo.
    @Transactional
    public RispostaComandiDto heartbeat(RichiestaStazioneDto richiesta) {

        // 1) Chi sta parlando? id_stazione + mac + token devono corrispondere al DB.
        Optional<Stazione> stazioneTrovata = verificaStazione(richiesta);
        if (stazioneTrovata.isEmpty()) {
            // Non riconosciuta: il firmware, leggendo questo campo, si ri-registra.
            // Tutti gli altri campi restano null e quindi (NON_NULL) non finiscono nel JSON.
            RispostaComandiDto risposta = new RispostaComandiDto();
            risposta.setRegistrazioneRichiesta(true);
            return risposta;
        }

        annotaRiavvio(stazioneTrovata.get(), richiesta);

        // 2) Riconosciuta: aggiorniamo il contatto e prepariamo gli ordini (parte comune con "dati").
        return aggiornaContattoERispondi(stazioneTrovata.get(), richiesta);
    }

    // Gestisce il pacchetto "dati" dell'ESP32: salva le misure dei sensori (pulite secondo BE-2)
    // e restituisce gli stessi ordini dell'heartbeat.
    // @Transactional: i due salvataggi (misura + stazione) avvengono "tutto o niente".
    // Se il secondo fallisce, anche il primo viene annullato (rollback): il firmware non riceve 200,
    // ritenta l'invio e non ci ritroviamo con la stessa misura salvata due volte.
    @Transactional
    public RispostaComandiDto dati(RichiestaStazioneDto richiesta) {

        // 1) Stessa verifica dell'heartbeat: stazione non riconosciuta → nessun salvataggio, si ri-registri.
        Optional<Stazione> stazioneTrovata = verificaStazione(richiesta);
        if (stazioneTrovata.isEmpty()) {
            RispostaComandiDto risposta = new RispostaComandiDto();
            risposta.setRegistrazioneRichiesta(true);
            return risposta;
        }
        Stazione stazione = stazioneTrovata.get();

        // 2) Le misure si salvano solo se la stazione è ATTIVA (approvata e collocata in un campo).
        //    Una stazione IN_ATTESA riceve attivo=false e non dovrebbe inviare dati; se lo fa comunque
        //    (es. firmware vecchio) i valori si ignorano, ma il contatto si aggiorna lo stesso (punto 3).
        OffsetDateTime oraMisura = oraDellaMisura(richiesta.getTsMisura());

        // Misura già salvata: era arrivata, ma la nostra conferma si è persa e la stazione l'ha rimandata.
        // Non si salva di nuovo (la pioggia si conterebbe due volte), ma si risponde 200: così smette di rimandarla.
        boolean doppione = richiesta.getTsMisura() != null
                && misuraRepository.existsByIdStazioneAndDataRicezione(stazione.getIdStazione(), oraMisura);

        if ("ATTIVA".equals(stazione.getStatoRegistrazione()) && !doppione) {

            Misura misura = new Misura();
            misura.setIdStazione(stazione.getIdStazione());
            // L'ora in cui la misura è stata FATTA: se è arrivata in ritardo finisce al posto giusto nei grafici.
            misura.setDataRicezione(oraMisura);

            // Valori dei sensori, ognuno passato da entroLimiti (BE-2): fuori limite → NULL.
            misura.setTemperaturaAria(entroLimiti(richiesta.getTempAria(), TEMP_ARIA_MIN, TEMP_ARIA_MAX));
            misura.setUmiditaAria(entroLimiti(richiesta.getUmidAria(), UMIDITA_MIN, UMIDITA_MAX));
            misura.setTemperaturaSuolo(entroLimiti(richiesta.getTempSuolo(), TEMP_SUOLO_MIN, TEMP_SUOLO_MAX));
            misura.setUmiditaSuolo(entroLimiti(richiesta.getUmidSuolo(), UMIDITA_MIN, UMIDITA_MAX));
            misura.setEcSuolo(entroLimiti(richiesta.getEcSuolo(), EC_MIN, EC_MAX));
            misura.setPhSuolo(entroLimiti(richiesta.getPhSuolo(), PH_MIN, PH_MAX));
            misura.setAzoto(entroLimiti(richiesta.getAzoto(), NPK_MIN, NPK_MAX));
            misura.setFosforo(entroLimiti(richiesta.getFosforo(), NPK_MIN, NPK_MAX));
            misura.setPotassio(entroLimiti(richiesta.getPotassio(), NPK_MIN, NPK_MAX));

            // Scatti del pluviometro: colonna NOT NULL. Mancante o negativo (impossibile) → 0, non NULL.
            // Si salva l'INCREMENTO ricevuto: il totale di pioggia si ottiene sommando le righe
            // e moltiplicando per stazioni.mm_per_scatto (pioggia_mm del pacchetto non si salva).
            Integer scatti = richiesta.getScatti();
            if (scatti == null || scatti < 0) {
                scatti = 0;
            }
            misura.setScatti(scatti);

            // Stato dei sensori: colonne NOT NULL. Boolean.TRUE.equals trasforma un null in false
            // ("non sappiamo se funziona" = trattato come guasto), senza NullPointerException.
            misura.setDhtOk(Boolean.TRUE.equals(richiesta.getDhtOk()));
            misura.setNpkOk(Boolean.TRUE.equals(richiesta.getNpkOk()));

            // Lettura chiesta con "Misura ora"? Lo dice il firmware nel campo "forzata".
            // Stesso trucco: firmware vecchio (campo assente → null) o false → false; solo true → true.
            misura.setForzata(Boolean.TRUE.equals(richiesta.getForzata()));

            // Segnale e uptime al momento della misura (copiati così come sono).
            misura.setRssi(richiesta.getRssi());
            misura.setUptimeS(richiesta.getUptimeS());

            // INSERT nella tabella misure.
            misuraRepository.save(misura);

            // Colore della stazione (VERDE / GIALLO / ROSSO / SCONOSCIUTO) calcolato sulla misura appena salvata,
            // confrontandola con le soglie delle colture della stazione (regola di Francesco in StatoService).
            // r.stato() = il colore, r.causa() = la frase che lo spiega (es. "rischio gelo, temperatura del suolo -1.5"), null se è tutto VERDE.
            // Solo se la misura è recente (al massimo 2 intervalli fa): una di ieri, consegnata adesso,
            // non deve cambiare il colore di oggi né far partire un'analisi AI.
            Duration eta = Duration.between(oraMisura, OffsetDateTime.now());
            boolean recente = eta.toMillis() <= 2L * stazione.getIntervalloMisurazioneMs();
            if (recente) {
                StatoService.RisultatoStato r = statoService.statoStazione(misura, coltureDellaStazione(stazione.getIdStazione()));
                stazione.setStato(r.stato());
                stazione.setCausaStato(r.causa());
            }
            // Niente save qui: lo fa aggiornaContattoERispondi al punto 3, insieme a ultimo_contatto (un solo UPDATE).

            // Analisi automatica della misura appena salvata: se qualche valore è critico (GIALLO / ROSSO)
            // logica nel servizio SuggerimentoService.
            if (recente) {
                suggerimentoService.analisiAutomatica(stazione, misura);
            }
        }

        // 3) Parte comune: ultimo contatto, ordini per la stazione, save della stazione.
        return aggiornaContattoERispondi(stazione, richiesta);
    }

    // Parte COMUNE ai pacchetti heartbeat e dati, da chiamare DOPO verificaStazione:
    // aggiorna i dati di contatto della stazione, prepara gli ordini e salva.
    // Tenerla in un solo posto evita di copiare le stesse righe in due metodi:
    // se un giorno cambia una regola (es. un nuovo comando one-shot), la si modifica una volta sola.
    private RispostaComandiDto aggiornaContattoERispondi(Stazione stazione, RichiestaStazioneDto richiesta) {

        RispostaComandiDto risposta = new RispostaComandiDto();

        // 1) Dati di contatto. L'ora è quella del SERVER, non il "ts" della stazione
        //    (regola del protocollo: l'orologio dell'ESP32 potrebbe essere sbagliato).
        //    È questo campo che useremo per capire se la stazione è offline (passo 14).
        stazione.setUltimoContatto(OffsetDateTime.now());

        // Gli altri valori li aggiorniamo solo se la stazione li ha mandati:
        // un campo mancante nel JSON arriva come null e non deve cancellare l'ultimo valore buono.
        if (richiesta.getRssi() != null) {
            stazione.setUltimoRssi(richiesta.getRssi());              // potenza del segnale Wi-Fi (dBm, es. -60)
        }
        if (richiesta.getUptimeS() != null) {
            stazione.setUltimoUptimeS(richiesta.getUptimeS());        // secondi dall'ultima accensione
        }
        if (richiesta.getFirmwareVersion() != null) {
            stazione.setFirmwareVersion(accorcia(richiesta.getFirmwareVersion()));
        }

        // La nostra ora: la stazione ci regola il suo orologio.
        risposta.setOra(Instant.now().getEpochSecond());

        // C'è un firmware nuovo per lei? Se sì aggiunge i campi agg_... alla risposta.
        firmwareService.proponi(stazione.getIdStazione(), richiesta.getFirmwareVersion(), risposta);

        // 2) La stazione deve lavorare? Solo se l'utente l'ha approvata (ATTIVA).
        //    IN_ATTESA o DISATTIVA → attivo = false: continua gli heartbeat ma non invia misure.
        //    "ATTIVA".equals(...) e non il contrario: se lo stato fosse null non esplode (niente NullPointerException).
        boolean attiva = "ATTIVA".equals(stazione.getStatoRegistrazione());
        risposta.setAttivo(attiva);

        // Intervalli presi dal DB e inviati SEMPRE (1 h / 60 s o quelli scelti dall'utente):
        // così una modifica fatta dal sito arriva alla stazione al primo contatto.
        risposta.setIntervalloMs(stazione.getIntervalloMisurazioneMs());
        risposta.setHeartbeatMs(stazione.getIntervalloHeartbeatMs());

        // 3) Comando one-shot "Misura ora": lo inviamo una sola volta e poi lo spegniamo nel DB,
        //    altrimenti la stazione rileggerebbe i sensori a ogni heartbeat (ogni minuto).
        //    Lo consegniamo solo a una stazione attiva: una in pausa non deve inviare misure,
        //    quindi la richiesta resta "in coda" finché la stazione non viene attivata.
        if (attiva && Boolean.TRUE.equals(stazione.getLetturaForzataRichiesta())) {
            risposta.setForzaLettura(true);
            stazione.setLetturaForzataRichiesta(false);
        }

        // 4) Un solo save per tutte le modifiche (contatto + eventuale azzeramento del comando): UPDATE.
        stazioneRepository.save(stazione);

        return risposta;
    }

    // L'ora da scrivere nella misura: quella dichiarata dalla stazione se è credibile, altrimenti quella del server.
    // Esempio: 1790000000 → 2026-09-21T13:33:20Z    null, anno 1970 o anno 2050 → adesso
    private OffsetDateTime oraDellaMisura(Long tsMisura) {
        OffsetDateTime adesso = OffsetDateTime.now();
        // Il confronto si fa sui numeri: un valore assurdo farebbe fallire la conversione in data.
        long secondi = adesso.toEpochSecond();
        if (tsMisura == null || tsMisura > secondi + FUTURO_MAX.toSeconds() || tsMisura < secondi - PASSATO_MAX.toSeconds()) {
            return adesso;
        }
        return OffsetDateTime.ofInstant(Instant.ofEpochSecond(tsMisura), ZoneOffset.UTC);
    }

    // Se l'uptime (secondi dall'accensione) è diminuito, la scheda si è riavviata: si scrive nel log il motivo.
    // Serve a capire da lontano se una stazione ha un problema (es. "watchdog" ogni giorno).
    private void annotaRiavvio(Stazione stazione, RichiestaStazioneDto richiesta) {
        Long prima = stazione.getUltimoUptimeS(), adesso = richiesta.getUptimeS();
        if (prima == null || adesso == null || adesso >= prima) {
            return;
        }
        // Solo lettere: un testo arrivato da fuori non deve poter scrivere righe finte nel log.
        String causa = richiesta.getCausaRiavvio() == null ? "sconosciuta" : richiesta.getCausaRiavvio().replaceAll("[^a-z]", "");
        log.warn("Stazione {} riavviata (causa: {}, era accesa da {} s, memoria minima {} byte, misure in attesa {})",
                stazione.getIdStazione(), causa, prima, richiesta.getMemoriaMinima(), richiesta.getMisureInAttesa());
    }

    // La versione del firmware è un testo breve ("1.0.0+1"): oltre i 50 caratteri è un errore e si taglia.
    private String accorcia(String testo) {
        return testo == null || testo.length() <= 50 ? testo : testo.substring(0, 50);
    }

    // Pulizia di un valore decimale (BE-2): restituisce il valore se è plausibile, altrimenti null.
    // Esempi con il pH (0..14):  6.8 → 6.8    17.3 → null    null → null (sensore guasto, resta null)
    private Double entroLimiti(Double valore, double min, double max) {
        // Lettura fallita: il firmware manda già null, lo lasciamo così (mai trasformarlo in 0).
        if (valore == null) {
            return null;
        }
        // isFinite scarta NaN e Infinito, che non sono misure: "NaN < min" è sempre false,
        // quindi senza questo controllo un NaN passerebbe il test sotto e finirebbe nel DB.
        if (!Double.isFinite(valore) || valore < min || valore > max) {
            return null;
        }
        return valore;
    }

    // Stessa cosa per i valori interi (EC, azoto, fosforo, potassio).
    // È un "overload": stesso nome, parametri di tipo diverso. Java sceglie quale usare
    // guardando il tipo dell'argomento: entroLimiti(Integer, ...) per gli interi, (Double, ...) per i decimali.
    // Per gli interi non serve isFinite: un Integer non può essere NaN o infinito.
    private Integer entroLimiti(Integer valore, int min, int max) {
        if (valore == null || valore < min || valore > max) {
            return null;
        }
        return valore;
    }

    // Restituisce le colture (con le loro soglie) associate a una stazione.
    // Serve a StatoService: il colore della stazione dipende dalle soglie delle SUE colture.
    // Esempio: stazione 1 con Olivo e Vite → [Coltura{Olivo...}, Coltura{Vite...}]
    private List<Coltura> coltureDellaStazione(Long idStazione) {

        // 1) Righe della tabella ponte: ognuna contiene solo la coppia (id_stazione, id_coltura).
        //    SELECT * FROM stazioni_colture WHERE id_stazione = ?
        List<Long> idColture = new ArrayList<>();
        for (StazioneColtura riga : stazioneColturaRepository.findByIdStazione(idStazione)) {
            idColture.add(riga.getIdColtura());   // ci teniamo solo l'id della coltura
        }

        // 2) Dagli id alle colture complete (nome + soglie), con una sola query:
        //    SELECT * FROM colture WHERE id_coltura IN (...)
        //    Se la lista è vuota (stazione senza colture) restituisce una lista vuota.
        return colturaRepository.findAllById(idColture);
    }

    // Usato dal controller per il download del firmware: la stazione è una delle nostre?
    @Transactional
    public boolean riconosciuta(RichiestaStazioneDto richiesta) {
        return verificaStazione(richiesta).isPresent();
    }

    // Controlla che chi manda heartbeat o dati sia davvero una stazione registrata:
    // id_stazione, mac e token devono corrispondere a quelli salvati nel DB.
    // Restituisce la stazione se tutto torna, una scatola VUOTA se qualcosa non va.
    // È private perché la useranno solo i metodi di questa classe (heartbeat e dati).
    private Optional<Stazione> verificaStazione(RichiestaStazioneDto richiesta) {

        // 1) Senza uno dei tre "documenti" la stazione non può essere riconosciuta.
        if (richiesta.getIdStazione() == null || richiesta.getMac() == null || richiesta.getToken() == null) {
            return Optional.empty();
        }

        // 2) Esiste una stazione con quell'id? La riga resta "bloccata" fino alla fine del metodo che ci ha chiamato:
        //    due pacchetti della stessa stazione si elaborano uno alla volta (vedi StazioneRepository).
        Optional<Stazione> stazioneTrovata = stazioneRepository.trovaEBlocca(richiesta.getIdStazione());
        if (stazioneTrovata.isEmpty()) {
            return Optional.empty();   // id inesistente (es. stazione cancellata dal DB)
        }
        Stazione stazione = stazioneTrovata.get();

        // 3) Il MAC deve essere quello registrato per quell'id.
        //    equalsIgnoreCase: nel DB è maiuscolo, la stazione potrebbe mandarlo minuscolo.
        if (!stazione.getMac().equalsIgnoreCase(richiesta.getMac())) {
            return Optional.empty();   // qualcuno usa l'id di un'altra scheda
        }

        // 4) Il token: nel DB c'è solo il suo hash, quindi facciamo l'hash di quello ricevuto
        //    e confrontiamo le due impronte. Stessa impronta = stesso token.
        String hashRicevuto = TokenUtil.hash(richiesta.getToken());
        if (!hashRicevuto.equals(stazione.getTokenHash())) {
            return Optional.empty();   // token sbagliato o vecchio (c'è stata una nuova registrazione)
        }

        // Tutti i controlli superati: la stazione è riconosciuta.
        return Optional.of(stazione);
    }
}
