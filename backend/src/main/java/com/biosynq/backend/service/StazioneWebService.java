package com.biosynq.backend.service;

import com.biosynq.backend.dto.CartaStazioneDto;
import com.biosynq.backend.dto.ConnessioneDto;
import com.biosynq.backend.dto.DettaglioStazioneDto;
import com.biosynq.backend.dto.LettureForzateDto;
import com.biosynq.backend.dto.ModificaStazioneDto;
import com.biosynq.backend.dto.PuntoGraficoDto;
import com.biosynq.backend.dto.RichiesteAiDto;
import com.biosynq.backend.dto.StatoColturaDto;
import com.biosynq.backend.entity.Campo;
import com.biosynq.backend.entity.Coltura;
import com.biosynq.backend.entity.Misura;
import com.biosynq.backend.entity.Stazione;
import com.biosynq.backend.entity.StazioneColtura;
import com.biosynq.backend.entity.Utente;
import com.biosynq.backend.repository.CampoRepository;
import com.biosynq.backend.repository.ColturaRepository;
import com.biosynq.backend.repository.MisuraRepository;
import com.biosynq.backend.repository.MisuraRepository.MediaGiornaliera;
import com.biosynq.backend.repository.StazioneColturaRepository;
import com.biosynq.backend.repository.StazioneRepository;
import com.biosynq.backend.repository.SuggerimentoRepository;
import com.biosynq.backend.repository.UtenteRepository;
import com.biosynq.backend.service.StatoService.RisultatoStato;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;   // "tutto o niente" sulle scritture
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

// Logica delle stazioni vista dal SITO (l'utente loggato che guarda le sue stazioni).
// È separato da StazioneService, che è la parte di Gabri e parla con l'ESP32:
// così lavoriamo su file diversi e non nascono conflitti in Git.
@Service
public class StazioneWebService {

    // Una stazione è offline se non si fa sentire da più di 3 intervalli di misura (decisione D4).
    // Con l'intervallo di default (1 ora) → offline dopo 3 ore di silenzio.
    private static final int INTERVALLI_PER_OFFLINE = 3;

    // Targhetta "Online": quanti heartbeat di fila possono mancare prima di dire che è scollegata.
    // Più un piccolo margine, perché un heartbeat può arrivare con qualche secondo di ritardo.
    private static final int HEARTBEAT_PERSI = 2;
    private static final Duration MARGINE_HEARTBEAT = Duration.ofSeconds(15);

    // Il fuso orario italiano: serve per dire dove inizia "un giorno" nelle medie giornaliere.
    // ZoneId sa anche dell'ora legale (in estate +2 ore da UTC, in inverno +1).
    private static final ZoneId ROMA = ZoneId.of("Europe/Rome");

    private final UtenteRepository utenteRepository;
    private final StazioneRepository stazioneRepository;
    private final MisuraRepository misuraRepository;
    private final CampoRepository campoRepository;
    private final StazioneColturaRepository stazioneColturaRepository;
    private final ColturaRepository colturaRepository;
    private final StatoService statoService;
    private final SuggerimentoRepository suggerimentoRepository;   // per contare i consigli di oggi
    private final SuggerimentoService suggerimentoService;         // per il limite giornaliero (di Mirko)
    private final PianoService pianoService;                       // per i limiti del piano (stazioni, storico)

    // Spring passa tutti i repository (e i service) all'avvio (iniezione delle dipendenze).
    public StazioneWebService(UtenteRepository utenteRepository, StazioneRepository stazioneRepository,
                              MisuraRepository misuraRepository, CampoRepository campoRepository,
                              StazioneColturaRepository stazioneColturaRepository,
                              ColturaRepository colturaRepository, StatoService statoService,
                              SuggerimentoRepository suggerimentoRepository,
                              SuggerimentoService suggerimentoService,
                              PianoService pianoService) {
        this.utenteRepository = utenteRepository;
        this.stazioneRepository = stazioneRepository;
        this.misuraRepository = misuraRepository;
        this.campoRepository = campoRepository;
        this.stazioneColturaRepository = stazioneColturaRepository;
        this.colturaRepository = colturaRepository;
        this.statoService = statoService;
        this.suggerimentoRepository = suggerimentoRepository;
        this.suggerimentoService = suggerimentoService;
        this.pianoService = pianoService;
    }

    // =====================================================================
    // METODI PUBBLICI (li chiama StazioneWebController)
    // =====================================================================

    // Le carte della Home: tutte le stazioni ATTIVE dell'utente loggato.
    // Le stazioni IN_ATTESA non ci sono: compariranno nella schermata "Aggiungi stazione".
    public List<CartaStazioneDto> carteDellUtente(String email) {
        Utente utente = utenteDaEmail(email);

        // Solo le SUE stazioni (isolamento tra utenti).
        List<Stazione> stazioni = stazioneRepository
                .findByIdUtenteAndStatoRegistrazioneOrderByIdStazione(utente.getIdUtente(), "ATTIVA");

        // Una carta per ogni stazione.
        List<CartaStazioneDto> carte = new ArrayList<>();
        for (Stazione stazione : stazioni) {
            carte.add(creaCarta(stazione));
        }
        return carte;
    }

    // La pagina di UNA stazione: la sua carta + il colore coltura per coltura (D4).
    public DettaglioStazioneDto dettaglio(String email, Long idStazione) {
        Stazione stazione = stazioneDellUtente(email, idStazione);   // 404 se non è sua
        Misura ultima = misuraRepository.findFirstByIdStazioneOrderByDataRicezioneDesc(idStazione).orElse(null);

        List<StatoColturaDto> colture = new ArrayList<>();
        for (Coltura coltura : coltureDellaStazione(idStazione)) {
            if (ultima == null) {
                // Stazione appena attivata: non c'è ancora niente da confrontare con le soglie.
                colture.add(new StatoColturaDto(coltura, "SCONOSCIUTO", "nessuna misura ricevuta"));
            } else {
                // Stessa regola usata per il colore della carta (StatoService), ma per una coltura sola.
                RisultatoStato r = statoService.statoColtura(ultima, coltura);
                colture.add(new StatoColturaDto(coltura, r.stato(), r.causa()));
            }
        }
        return new DettaglioStazioneDto(creaCarta(stazione), colture, stazione.getFirmwareVersion());
    }

    // Il contatore "ti restano N richieste" (FE-6).
    // Conta come il controllo di Mirko in richiediAnalisiManuale: consigli MANUALI di questa stazione
    // creati da mezzanotte (ora italiana). Così il numero sul sito e il 429 del backend vanno d'accordo.
    public RichiesteAiDto richiesteAi(String email, Long idStazione) {
        Stazione stazione = stazioneDellUtente(email, idStazione);   // 404 se non è sua

        // Mezzanotte di oggi in Italia, es. 2026-12-02T00:00+01:00
        OffsetDateTime inizioGiornata = LocalDate.now(ROMA).atStartOfDay(ROMA).toOffsetDateTime();
        long fatteOggi = suggerimentoRepository
                .countByIdStazioneAndTipoAnalisiAndDataCreazioneAfter(idStazione, "MANUALE", inizioGiornata);

        int limite = suggerimentoService.limiteGiornalieroUtente(stazione.getIdUtente());

        // Math.max(0, ...) = mai un numero negativo (se un giorno il limite scendesse sotto quelle già fatte).
        // (int) perché fatteOggi è un long: la sottrazione darebbe un long, il DTO vuole un int.
        int rimaste = (int) Math.max(0, limite - fatteOggi);
        return new RichiesteAiDto(rimaste, limite);
    }

    // Modifica di una stazione dal sito: nome, campo e colture (FE-7).
    // @Transactional = "tutto o niente": se qualcosa va storto a metà (es. errore dopo aver tolto
    // una coltura), il database torna com'era prima, invece di restare mezzo modificato.
    @Transactional
    public DettaglioStazioneDto modifica(String email, Long idStazione, ModificaStazioneDto dati) {
        Stazione stazione = stazioneDellUtente(email, idStazione);   // 404 se non è sua

        // Una stazione IN_ATTESA non si "modifica": si ATTIVA, con la procedura "Aggiungi stazione"
        // (che la mette ATTIVA e azzera la pioggia). 409 = la richiesta non va bene per lo stato attuale.
        if ("IN_ATTESA".equals(stazione.getStatoRegistrazione())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "la stazione non è ancora stata attivata");
        }

        // 1) Il campo deve essere dell'utente: altrimenti potrebbe mettere la sua stazione nel campo di un altro.
        //    400 (e non 404): la stazione esiste, è sbagliato quello che ci è stato mandato.
        campoRepository.findByIdCampoAndIdUtente(dati.idCampo(), stazione.getIdUtente())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "campo non valido"));

        // 2) Le colture devono esistere tutte.
        //    Set = un insieme SENZA doppioni: se il sito mandasse [1, 1, 4] diventa {1, 4}.
        Set<Long> idNuove = new HashSet<>(dati.idColture());
        List<Coltura> coltureNuove = colturaRepository.findAllById(idNuove);
        // findAllById restituisce solo quelle che trova: se ne trova meno, qualche id era inventato.
        if (coltureNuove.size() != idNuove.size()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "coltura non valida");
        }

        // 3) Posizione: o tutte e due le coordinate o nessuna. Mezzo punto (solo latitudine) non ha senso.
        //    (dati.latitudine() == null) vale true/false: se i due "è vuoto?" sono diversi, ne manca una.
        if ((dati.latitudine() == null) != (dati.longitudine() == null)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "posizione incompleta");
        }

        // 4) Nome, campo e posizione: save su un oggetto CON id = UPDATE (come per i campi e la chiave).
        stazione.setNome(dati.nome().trim());
        stazione.setIdCampo(dati.idCampo());
        stazione.setLatitudine(dati.latitudine());
        stazione.setLongitudine(dati.longitudine());

        // 5) Colture: confrontiamo quelle che ci sono con quelle nuove e tocchiamo solo le differenze.
        //    Es. prima {Olivo, Mandorlo}, ora {Olivo, Vite} → si toglie Mandorlo, si aggiunge Vite, Olivo resta.
        Set<Long> idAttuali = new HashSet<>();
        for (StazioneColtura riga : stazioneColturaRepository.findByIdStazione(idStazione)) {
            idAttuali.add(riga.getIdColtura());
            if (!idNuove.contains(riga.getIdColtura())) {
                stazioneColturaRepository.delete(riga);   // c'era, ora non è più spuntata → via
            }
        }
        for (Long idColtura : idNuove) {
            if (!idAttuali.contains(idColtura)) {
                // non c'era → nuova riga nella tabella ponte (costruttore con tutti i campi, @AllArgsConstructor)
                stazioneColturaRepository.save(new StazioneColtura(idStazione, idColtura));
            }
        }

        // 6) Ricalcolo SUBITO del colore della carta con le colture nuove (deciso il 6/12):
        //    il colore dipende solo da ultima misura + colture, quindi non serve aspettare la prossima misura.
        //    Senza misure resta com'è (SCONOSCIUTO): non c'è niente da confrontare.
        misuraRepository.findFirstByIdStazioneOrderByDataRicezioneDesc(idStazione).ifPresent(ultima -> {
            RisultatoStato r = statoService.statoStazione(ultima, coltureNuove);
            stazione.setStato(r.stato());
            stazione.setCausaStato(r.causa());
        });

        stazioneRepository.save(stazione);

        // Rispondiamo con la pagina della stazione già aggiornata (stessa forma di GET /api/v1/stazioni/{id}).
        return dettaglio(email, idStazione);
    }

    // I punti dei grafici dello storico. periodo = "24h", "7g" oppure "30g" (D7).
    public List<PuntoGraficoDto> misure(String email, Long idStazione, String periodo) {
        Stazione stazione = stazioneDellUtente(email, idStazione);   // 404 se non è sua

        // LIMITE DEL PIANO (C11, requisito BE-3 "storico sulla base del piano"):
        // il grafico a 30 giorni solo se il piano conserva almeno 30 giorni (Free = 7 → 403, Pro = 30 → ok).
        // L'utente lo prendiamo dalla stazione: è sicuramente il suo (controllato qui sopra).
        if ("30g".equals(periodo)
                && pianoService.pianoAttivo(stazione.getIdUtente()).getGiorniStorico() < 30) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "il grafico a 30 giorni non è incluso nel piano");
        }

        // switch con -> (come in gravita() di StatoService): ogni caso restituisce direttamente un valore.
        return switch (periodo) {
            case "24h" -> misureUltime24h(stazione);
            case "7g"  -> medieGiornaliere(stazione, 7);
            case "30g" -> medieGiornaliere(stazione, 30);
            // Qualsiasi altro valore (es. ?periodo=pippo) → 400 Bad Request: la richiesta è sbagliata.
            default -> throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "periodo non valido: usa 24h, 7g o 30g");
        };
    }

    // "MISURA ORA": l'utente chiede una lettura immediata dei sensori.
    // Il server non può chiamare la stazione: accende solo un "promemoria" nel database
    // (lettura_forzata_richiesta). Al prossimo heartbeat, entro circa 60 secondi, aggiornaContattoERispondi
    // (StazioneService, di Gabri) consegna il comando forza_lettura e spegne il promemoria.
    // @Transactional: lettura e salvataggio insieme, così un heartbeat nello stesso istante non fa perdere la richiesta.
    @Transactional
    public void misuraOra(String email, Long idStazione) {
        Stazione stazione = stazioneDellUtente(email, idStazione);   // 404 se non è sua

        // 409 = la richiesta è giusta, ma la stazione adesso non può eseguirla.
        if (!"ATTIVA".equals(stazione.getStatoRegistrazione()) || eOffline(stazione)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "la stazione non è collegata");
        }

        // Richiesta già in coda (es. due clic, o due schede aperte): basta quella, non serve ripeterla.
        if (Boolean.TRUE.equals(stazione.getLetturaForzataRichiesta())) {
            return;
        }

        // LIMITE DEL PIANO: quante letture forzate sono già ARRIVATE oggi (da mezzanotte, ora italiana).
        // Contiamo quelle arrivate e non i clic: se la stazione non risponde, la richiesta non è consumata.
        // Il conto è lo stesso del contatore mostrato sul sito, così i due vanno sempre d'accordo.
        if (contaLettureForzate(stazione).rimaste() == 0) {
            // 429 Too Many Requests, come per i consigli dell'AI
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS, "limite giornaliero di letture raggiunto");
        }

        stazione.setLetturaForzataRichiesta(true);
        stazioneRepository.save(stazione);
    }

    // Il contatore accanto a "Misura ora".
    public LettureForzateDto lettureForzate(String email, Long idStazione) {
        return contaLettureForzate(stazioneDellUtente(email, idStazione));   // 404 se non è sua
    }

    // Quante letture immediate restano oggi = limite del piano - quelle già arrivate da mezzanotte (ora italiana).
    private LettureForzateDto contaLettureForzate(Stazione stazione) {
        OffsetDateTime inizioGiornata = LocalDate.now(ROMA).atStartOfDay(ROMA).toOffsetDateTime();
        long fatteOggi = misuraRepository
                .countByIdStazioneAndForzataTrueAndDataRicezioneAfter(stazione.getIdStazione(), inizioGiornata);
        int limite = pianoService.pianoAttivo(stazione.getIdUtente()).getMaxLettureForzate();
        // Math.max(0, ...) = mai un numero negativo; (int) perché fatteOggi è un long.
        return new LettureForzateDto((int) Math.max(0, limite - fatteOggi), limite);
    }

    // La targhetta Online / Offline: la stazione si sta facendo sentire ADESSO?
    // Con un heartbeat ogni 60 secondi → offline dopo 2 × 60 + 15 = 135 secondi di silenzio.
    // È diverso da eOffline (3 intervalli di misura, cioè 3 ore): quello dice se i DATI sono troppo vecchi
    // per fidarsi del colore, questo dice se la stazione è collegata in questo momento.
    public ConnessioneDto connessione(String email, Long idStazione) {
        Stazione stazione = stazioneDellUtente(email, idStazione);   // 404 se non è sua
        OffsetDateTime ultimo = stazione.getUltimoContatto();
        if (ultimo == null) {
            return new ConnessioneDto(false, null);   // non si è mai fatta sentire
        }
        Duration limite = Duration.ofMillis((long) stazione.getIntervalloHeartbeatMs() * HEARTBEAT_PERSI)
                .plus(MARGINE_HEARTBEAT);
        return new ConnessioneDto(ultimo.plus(limite).isAfter(OffsetDateTime.now()), ultimo);
    }

    // LIMITE DEL PIANO (C11): l'utente può attivare un'altra stazione? Se no → 403.
    // Free = 1 stazione, Pro = 10. Contano solo quelle già attivate (non le IN_ATTESA, vedi StazioneRepository).
    // Pubblico perché lo chiama l'attivazione ("Aggiungi stazione"), che sta in AttivazioneStazioneService di Gabri:
    // così nel suo file basta una riga.
    public void controllaLimiteStazioni(Long idUtente) {
        int maxStazioni = pianoService.pianoAttivo(idUtente).getMaxStazioni();
        if (stazioneRepository.countByIdUtenteAndStatoRegistrazioneNot(idUtente, "IN_ATTESA") >= maxStazioni) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "limite di stazioni del piano raggiunto");
        }
    }

    // =====================================================================
    // GRAFICI
    // =====================================================================

    // 24 ore: un punto per ogni misura, così come è arrivata.
    private List<PuntoGraficoDto> misureUltime24h(Stazione stazione) {
        OffsetDateTime ventiquattroOreFa = OffsetDateTime.now().minusHours(24);
        List<Misura> misure = misuraRepository
                .findByIdStazioneAndDataRicezioneAfterOrderByDataRicezione(stazione.getIdStazione(), ventiquattroOreFa);

        List<PuntoGraficoDto> punti = new ArrayList<>();
        OffsetDateTime precedente = null;   // orario della misura prima, per sapere in quante ore è caduta la pioggia
        for (Misura m : misure) {
            // Ore tra questa misura e la precedente: di solito 1, meno dopo un "Misura ora".
            // Per la prima misura (o due misure quasi insieme) si usa l'intervallo della stazione.
            double ore = oreIntervallo(stazione);
            if (precedente != null) {
                long minuti = Duration.between(precedente, m.getDataRicezione()).toMinutes();
                if (minuti >= 5) {
                    ore = minuti / 60.0;
                }
            }
            precedente = m.getDataRicezione();
            Double mm = millimetri(stazione, m.getScatti());

            punti.add(new PuntoGraficoDto(
                    m.getDataRicezione(),
                    m.getTemperaturaAria(),
                    m.getUmiditaAria(),
                    m.getTemperaturaSuolo(),
                    m.getUmiditaSuolo(),
                    decimale(m.getEcSuolo()),
                    m.getPhSuolo(),
                    decimale(m.getAzoto()),
                    decimale(m.getFosforo()),
                    decimale(m.getPotassio()),
                    mm,
                    forza(mm, ore),
                    null                       // ore di pioggia: ha senso solo per un giorno intero
            ));
        }
        return punti;
    }

    // 7 o 30 giorni: un punto per giorno, con le medie calcolate dal database (AVG + GROUP BY).
    private List<PuntoGraficoDto> medieGiornaliere(Stazione stazione, int giorni) {
        // Da quando partire: la mezzanotte italiana di (giorni - 1) giorni fa.
        // Es. "7g" il 25/11 → dalla mezzanotte del 19/11 → giorni 19, 20, ..., 25 = 7 giorni (oggi compreso).
        LocalDate oggi = LocalDate.now(ROMA);
        OffsetDateTime da = oggi.minusDays(giorni - 1).atStartOfDay(ROMA).toOffsetDateTime();

        List<PuntoGraficoDto> punti = new ArrayList<>();
        for (MediaGiornaliera g : misuraRepository.medieGiornaliere(stazione.getIdStazione(), da)) {
            // Il database ci dà il giorno come testo ("2026-11-25"): lo trasformiamo nella mezzanotte italiana.
            OffsetDateTime mezzanotte = LocalDate.parse(g.getGiorno()).atStartOfDay(ROMA).toOffsetDateTime();
            punti.add(new PuntoGraficoDto(
                    mezzanotte,
                    g.getTemperaturaAria(),
                    g.getUmiditaAria(),
                    g.getTemperaturaSuolo(),
                    g.getUmiditaSuolo(),
                    g.getEcSuolo(),
                    g.getPhSuolo(),
                    g.getAzoto(),
                    g.getFosforo(),
                    g.getPotassio(),
                    millimetri(stazione, g.getScatti()),
                    // picco: la misura più piovosa del giorno, divisa per la durata normale di un intervallo
                    forza(millimetri(stazione, g.getScattiMax()), oreIntervallo(stazione)),
                    g.getMisureConPioggia().intValue()
            ));
        }
        // NB: un giorno senza nessuna misura (stazione spenta) semplicemente non c'è nella lista.
        return punti;
    }

    // =====================================================================
    // PEZZI IN COMUNE
    // =====================================================================

    // Dall'email (presa dal cookie) ricaviamo l'utente.
    private Utente utenteDaEmail(String email) {
        return utenteRepository.findByEmail(email)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "utente non trovato"));
    }

    // La stazione chiesta, SOLO se è dell'utente loggato. Altrimenti 404.
    // 404 e non 403 di proposito: con 403 diremmo "esiste, ma non è tua", cioè daremmo un'informazione
    // a chi prova gli id a caso. Con 404 una stazione altrui e una inesistente sembrano uguali.
    private Stazione stazioneDellUtente(String email, Long idStazione) {
        Utente utente = utenteDaEmail(email);
        return stazioneRepository.findByIdStazioneAndIdUtente(idStazione, utente.getIdUtente())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "stazione non trovata"));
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

        // I nomi delle colture, es. ["Olivo", "Mandorlo"].
        List<String> nomiColture = new ArrayList<>();
        for (Coltura coltura : coltureDellaStazione(id)) {
            nomiColture.add(coltura.getNomeColtura());
        }

        return new CartaStazioneDto(
                id,
                stazione.getNome(),
                stazione.getIdCampo(),
                nomeCampo(stazione.getIdCampo()),
                nomiColture,
                stazione.getStato(),
                stazione.getCausaStato(),
                offline,
                stazione.getUltimoContatto(),
                pioggiaUltime24h(stazione),
                staPiovendo,
                // Il record riempie i campi PER POSIZIONE: l'ordine deve essere identico a CartaStazioneDto.
                // Attenzione a non scambiare latitudine e longitudine: sono entrambe Double, quindi Java
                // compila lo stesso, ma il pallino finirebbe dall'altra parte del mondo
                stazione.getLatitudine(),
                stazione.getLongitudine(),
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

    // mm di pioggia per un punto del grafico: scatti × mm per scatto, con 2 cifre dopo la virgola.
    // 2 e non 1 come sulla carta: il frontend sommerà i punti (es. barre ora per ora)
    // e tanti piccoli arrotondamenti sommati darebbero un totale sbagliato.
    private Double millimetri(Stazione stazione, long scatti) {
        return stazione.getMmPerScatto()
                .multiply(BigDecimal.valueOf(scatti))
                .setScale(2, RoundingMode.HALF_UP)
                .doubleValue();
    }

    // Durata normale di un intervallo di misura, in ore (default 3 600 000 ms = 1 ora).
    private double oreIntervallo(Stazione stazione) {
        return stazione.getIntervalloMisurazioneMs() / 3_600_000.0;
    }

    // Forza della pioggia in mm all'ora: millimetri caduti diviso le ore in cui sono caduti.
    // Arrotondata a 1 decimale (es. 2.5 mm in 0.5 ore → 5.0 mm/h).
    private Double forza(Double mm, double ore) {
        return BigDecimal.valueOf(mm / ore).setScale(1, RoundingMode.HALF_UP).doubleValue();
    }

    // Integer → Double, lasciando null se il sensore era guasto (null.doubleValue() darebbe NullPointerException).
    private Double decimale(Integer valore) {
        return valore == null ? null : valore.doubleValue();
    }

    // Il nome del campo, oppure null se la stazione non ne ha uno.
    private String nomeCampo(Long idCampo) {
        if (idCampo == null) {
            return null;
        }
        // .map(Campo::getNomeCampo) = se la scatola contiene un campo, sostituiscilo con il suo nome.
        return campoRepository.findById(idCampo).map(Campo::getNomeCampo).orElse(null);
    }

    // Le colture della stazione (intere, con le soglie).
    // Due passaggi: prima la tabella ponte (solo gli id), poi la tabella colture.
    private List<Coltura> coltureDellaStazione(Long idStazione) {
        List<Long> idColture = new ArrayList<>();
        for (StazioneColtura riga : stazioneColturaRepository.findByIdStazione(idStazione)) {
            idColture.add(riga.getIdColtura());
        }
        // findAllById = SELECT * FROM colture WHERE id_coltura IN (1, 4, ...): una sola query per tutte.
        return colturaRepository.findAllById(idColture);
    }
}
