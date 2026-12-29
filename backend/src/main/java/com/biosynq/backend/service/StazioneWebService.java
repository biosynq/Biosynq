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
import org.springframework.transaction.annotation.Transactional;   // per salvare più cose "tutto o niente"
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

// La logica delle stazioni dal lato del sito, cioè quello che serve all'utente che guarda le sue stazioni.
// L'abbiamo tenuto separato da StazioneService, che è la parte di Gabri e parla con l'ESP32,
// così lavoriamo su file diversi e non ci facciamo conflitti su Git
@Service
public class StazioneWebService {

    // una stazione è offline se non si fa sentire da più di 3 intervalli di misura.
    // con l'intervallo normale di 1 ora vuol dire dopo 3 ore che non manda niente
    private static final int INTERVALLI_PER_OFFLINE = 3;

    // per la targhetta Online: quanti heartbeat di fila possono mancare prima di dire che è scollegata,
    // più un po' di margine perché un heartbeat può arrivare con qualche secondo di ritardo
    private static final int HEARTBEAT_PERSI = 2;
    private static final Duration MARGINE_HEARTBEAT = Duration.ofSeconds(15);

    // il fuso orario italiano, serve per sapere quando inizia un giorno nelle medie giornaliere.
    // ZoneId tiene conto anche dell'ora legale (d'estate siamo 2 ore avanti a UTC, d'inverno 1)
    private static final ZoneId ROMA = ZoneId.of("Europe/Rome");

    private final UtenteRepository utenteRepository;
    private final StazioneRepository stazioneRepository;
    private final MisuraRepository misuraRepository;
    private final CampoRepository campoRepository;
    private final StazioneColturaRepository stazioneColturaRepository;
    private final ColturaRepository colturaRepository;
    private final StatoService statoService;
    private final SuggerimentoRepository suggerimentoRepository;   // ci serve per contare i consigli di oggi
    private final SuggerimentoService suggerimentoService;         // per il limite al giorno dei consigli (è di Mirko)
    private final PianoService pianoService;                       // per i limiti del piano su stazioni e storico

    // tutti i repository e i service ce li passa Spring quando parte (iniezione delle dipendenze)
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

    // Metodi pubblici, quelli che chiama StazioneWebController

    // le carte della Home, cioè tutte le stazioni ATTIVE di chi ha fatto il login.
    // quelle IN_ATTESA qui non ci sono, si vedono nella schermata "Aggiungi stazione"
    public List<CartaStazioneDto> carteDellUtente(String email) {
        Utente utente = utenteDaEmail(email);

        // prendiamo solo le stazioni sue, così gli utenti restano separati
        List<Stazione> stazioni = stazioneRepository
                .findByIdUtenteAndStatoRegistrazioneOrderByIdStazione(utente.getIdUtente(), "ATTIVA");

        // e facciamo una carta per ogni stazione
        List<CartaStazioneDto> carte = new ArrayList<>();
        for (Stazione stazione : stazioni) {
            carte.add(creaCarta(stazione));
        }
        return carte;
    }

    // i dati della pagina di una stazione: la sua carta e in più il colore coltura per coltura
    public DettaglioStazioneDto dettaglio(String email, Long idStazione) {
        Stazione stazione = stazioneDellUtente(email, idStazione);   // se non è sua risponde 404
        Misura ultima = misuraRepository.findFirstByIdStazioneOrderByDataRicezioneDesc(idStazione).orElse(null);

        List<StatoColturaDto> colture = new ArrayList<>();
        for (Coltura coltura : coltureDellaStazione(idStazione)) {
            if (ultima == null) {
                // stazione appena attivata, non c'è ancora una misura da confrontare con le soglie
                colture.add(new StatoColturaDto(coltura, "SCONOSCIUTO", "nessuna misura ricevuta"));
            } else {
                // stessa regola del colore della carta (StatoService), solo che qui è per una coltura alla volta
                RisultatoStato r = statoService.statoColtura(ultima, coltura);
                colture.add(new StatoColturaDto(coltura, r.stato(), r.causa()));
            }
        }
        return new DettaglioStazioneDto(creaCarta(stazione), colture, stazione.getFirmwareVersion());
    }

    // il contatore "ti restano N richieste" dei consigli AI (FE-6).
    // Conta allo stesso modo del controllo di Mirko in richiediAnalisiManuale, cioè i consigli MANUALI
    // di questa stazione fatti da mezzanotte (ora italiana). Così il numero sul sito e il 429 del backend tornano sempre
    public RichiesteAiDto richiesteAi(String email, Long idStazione) {
        Stazione stazione = stazioneDellUtente(email, idStazione);   // se non è sua risponde 404

        // la mezzanotte di oggi in Italia, viene fuori tipo 2026-12-02T00:00+01:00
        OffsetDateTime inizioGiornata = LocalDate.now(ROMA).atStartOfDay(ROMA).toOffsetDateTime();
        long fatteOggi = suggerimentoRepository
                .countByIdStazioneAndTipoAnalisiAndDataCreazioneAfter(idStazione, "MANUALE", inizioGiornata);

        int limite = suggerimentoService.limiteGiornalieroUtente(stazione.getIdUtente());

        // Math.max(0, ...) prende il più grande tra 0 e il risultato, così non viene mai negativo
        // (potrebbe succedere se il limite scendesse sotto quelle già fatte).
        // il (int) serve perché fatteOggi è un long, quindi la sottrazione dà un long, ma il DTO vuole un int
        int rimaste = (int) Math.max(0, limite - fatteOggi);
        return new RichiesteAiDto(rimaste, limite);
    }

    // la modifica di una stazione dal sito: nome, campo, colture e posizione (FE-7).
    // Transactional fa "tutto o niente": se qualcosa va storto a metà (tipo un errore dopo aver tolto
    // una coltura) il database torna com'era prima e non resta modificato a metà
    @Transactional
    public DettaglioStazioneDto modifica(String email, Long idStazione, ModificaStazioneDto dati) {
        Stazione stazione = stazioneDellUtente(email, idStazione);   // se non è sua risponde 404

        // una stazione IN_ATTESA non si modifica, si attiva con "Aggiungi stazione"
        // (che la mette ATTIVA e azzera la pioggia). 409 perché la richiesta non va bene per lo stato in cui è
        if ("IN_ATTESA".equals(stazione.getStatoRegistrazione())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "la stazione non è ancora stata attivata");
        }

        // prima controlliamo che il campo sia dell'utente, sennò potrebbe mettere la sua stazione nel campo di un altro.
        // 400 e non 404, perché la stazione c'è, è sbagliato quello che ci hanno mandato
        campoRepository.findByIdCampoAndIdUtente(dati.idCampo(), stazione.getIdUtente())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "campo non valido"));

        // poi che le colture esistano tutte.
        // Set è un insieme senza doppioni: se il sito mandasse [1, 1, 4] diventerebbe {1, 4}
        Set<Long> idNuove = new HashSet<>(dati.idColture());
        List<Coltura> coltureNuove = colturaRepository.findAllById(idNuove);
        // findAllById restituisce solo quelle che trova, quindi se ne trova meno vuol dire che qualche id era inventato
        if (coltureNuove.size() != idNuove.size()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "coltura non valida");
        }

        // la posizione o ha tutte e due le coordinate o nessuna, mezzo punto (solo latitudine) non ha senso.
        // (dati.latitudine() == null) vale true o false: se le due risposte sono diverse vuol dire che ne manca una
        if ((dati.latitudine() == null) != (dati.longitudine() == null)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "posizione incompleta");
        }

        // ora cambiamo nome, campo e posizione. La stazione ha già l'id, quindi il save più giù farà una UPDATE
        stazione.setNome(dati.nome().trim());
        stazione.setIdCampo(dati.idCampo());
        stazione.setLatitudine(dati.latitudine());
        stazione.setLongitudine(dati.longitudine());

        // per le colture confrontiamo quelle che c'erano con quelle nuove e cambiamo solo le differenze.
        // Se prima c'erano Olivo e Mandorlo e ora Olivo e Vite, togliamo Mandorlo, aggiungiamo Vite e Olivo resta com'è
        Set<Long> idAttuali = new HashSet<>();
        for (StazioneColtura riga : stazioneColturaRepository.findByIdStazione(idStazione)) {
            idAttuali.add(riga.getIdColtura());
            if (!idNuove.contains(riga.getIdColtura())) {
                stazioneColturaRepository.delete(riga);   // c'era ma ora non è più spuntata, la togliamo
            }
        }
        for (Long idColtura : idNuove) {
            if (!idAttuali.contains(idColtura)) {
                // non c'era, quindi aggiungiamo una riga nella tabella ponte
                // (il costruttore con tutti i campi lo crea Lombok con @AllArgsConstructor)
                stazioneColturaRepository.save(new StazioneColtura(idStazione, idColtura));
            }
        }

        // ricalcoliamo subito il colore della carta con le colture nuove. Il colore dipende solo
        // dall'ultima misura e dalle colture, quindi non serve aspettare la prossima misura.
        // se non ci sono misure resta com'è (SCONOSCIUTO), non c'è niente da confrontare
        misuraRepository.findFirstByIdStazioneOrderByDataRicezioneDesc(idStazione).ifPresent(ultima -> {
            RisultatoStato r = statoService.statoStazione(ultima, coltureNuove);
            stazione.setStato(r.stato());
            stazione.setCausaStato(r.causa());
        });

        stazioneRepository.save(stazione);

        // rispondiamo con la pagina della stazione già aggiornata, uguale a quella di GET /api/v1/stazioni/{id}
        return dettaglio(email, idStazione);
    }

    // i punti dei grafici dello storico. periodo può essere "24h", "7g" oppure "30g"
    public List<PuntoGraficoDto> misure(String email, Long idStazione, String periodo) {
        Stazione stazione = stazioneDellUtente(email, idStazione);   // se non è sua risponde 404

        // il limite del piano (requisito BE-3, storico in base al piano): il grafico a 30 giorni
        // si può vedere solo se il piano tiene almeno 30 giorni. Col Free sono 7 e risponde 403, col Pro va bene.
        // l'utente lo prendiamo dalla stazione, che di sicuro è sua perché l'abbiamo controllato sopra
        if ("30g".equals(periodo)
                && pianoService.pianoAttivo(stazione.getIdUtente()).getGiorniStorico() < 30) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "il grafico a 30 giorni non è incluso nel piano");
        }

        // lo switch con la freccia (come in gravita() di StatoService): ogni case restituisce subito un valore
        return switch (periodo) {
            case "24h" -> misureUltime24h(stazione);
            case "7g"  -> medieGiornaliere(stazione, 7);
            case "30g" -> medieGiornaliere(stazione, 30);
            // qualsiasi altra cosa, tipo ?periodo=pippo, è una richiesta sbagliata e risponde 400
            default -> throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "periodo non valido: usa 24h, 7g o 30g");
        };
    }

    // "Misura ora": l'utente chiede una lettura dei sensori subito.
    // Il server non può chiamare lui la stazione, quindi accende solo un promemoria nel database
    // (lettura_forzata_richiesta). Al prossimo heartbeat, più o meno entro un minuto, aggiornaContattoERispondi
    // (in StazioneService, di Gabri) passa alla stazione il comando forza_lettura e spegne il promemoria
    // @Transactional: lettura e salvataggio insieme, così un heartbeat nello stesso istante non fa perdere la richiesta.
    @Transactional
    public void misuraOra(String email, Long idStazione) {
        Stazione stazione = stazioneDellUtente(email, idStazione);   // se non è sua risponde 404

        // 409 perché la richiesta va bene, ma adesso la stazione non la può fare
        if (!"ATTIVA".equals(stazione.getStatoRegistrazione()) || eOffline(stazione)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "la stazione non è collegata");
        }

        // se c'è già una richiesta in coda (doppio clic, o due schede aperte) basta quella, non la ripetiamo.
        // Boolean.TRUE.equals(...) funziona anche se il valore è null, senza dare errore
        if (Boolean.TRUE.equals(stazione.getLetturaForzataRichiesta())) {
            return;
        }

        // il limite del piano: quante letture forzate sono già arrivate oggi (da mezzanotte, ora italiana).
        // contiamo quelle arrivate e non i clic, così se la stazione non risponde la richiesta non si perde.
        // il conto è uguale a quello del contatore sul sito, così i numeri tornano sempre
        if (contaLettureForzate(stazione).rimaste() == 0) {
            // 429 (troppe richieste), come per i consigli dell'AI
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS, "limite giornaliero di letture raggiunto");
        }

        stazione.setLetturaForzataRichiesta(true);
        stazioneRepository.save(stazione);
    }

    // il contatore vicino a "Misura ora"
    public LettureForzateDto lettureForzate(String email, Long idStazione) {
        return contaLettureForzate(stazioneDellUtente(email, idStazione));   // se non è sua risponde 404
    }

    // quante letture immediate restano oggi: il limite del piano meno quelle già arrivate da mezzanotte (ora italiana)
    private LettureForzateDto contaLettureForzate(Stazione stazione) {
        OffsetDateTime inizioGiornata = LocalDate.now(ROMA).atStartOfDay(ROMA).toOffsetDateTime();
        long fatteOggi = misuraRepository
                .countByIdStazioneAndForzataTrueAndDataRicezioneAfter(stazione.getIdStazione(), inizioGiornata);
        int limite = pianoService.pianoAttivo(stazione.getIdUtente()).getMaxLettureForzate();
        // come in richiesteAi: Math.max per non andare sotto zero, (int) perché fatteOggi è un long
        return new LettureForzateDto((int) Math.max(0, limite - fatteOggi), limite);
    }

    // La targhetta Online / Offline: la stazione si sta facendo sentire in questo momento?
    // Con un heartbeat ogni 60 secondi diventa offline dopo 2 × 60 + 15 = 135 secondi di silenzio.
    // Non è la stessa cosa di eOffline (3 intervalli di misura, cioè 3 ore). Quello dice se i dati sono
    // troppo vecchi per fidarsi del colore, questo dice se la stazione è collegata adesso
    public ConnessioneDto connessione(String email, Long idStazione) {
        Stazione stazione = stazioneDellUtente(email, idStazione);   // se non è sua risponde 404
        OffsetDateTime ultimo = stazione.getUltimoContatto();
        if (ultimo == null) {
            return new ConnessioneDto(false, null);   // non ha mai mandato niente
        }
        Duration limite = Duration.ofMillis((long) stazione.getIntervalloHeartbeatMs() * HEARTBEAT_PERSI)
                .plus(MARGINE_HEARTBEAT);
        // è online se l'ultimo contatto più il limite è ancora nel futuro
        return new ConnessioneDto(ultimo.plus(limite).isAfter(OffsetDateTime.now()), ultimo);
    }

    // il limite del piano sulle stazioni: l'utente ne può attivare un'altra? se no risponde 403.
    // Col Free se ne può avere 1, col Pro 10. Contano solo quelle già attivate e non le IN_ATTESA (vedi StazioneRepository).
    // È public perché lo chiama l'attivazione ("Aggiungi stazione"), che sta in AttivazioneStazioneService di Gabri,
    // così nel suo file gli basta una riga
    public void controllaLimiteStazioni(Long idUtente) {
        int maxStazioni = pianoService.pianoAttivo(idUtente).getMaxStazioni();
        if (stazioneRepository.countByIdUtenteAndStatoRegistrazioneNot(idUtente, "IN_ATTESA") >= maxStazioni) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "limite di stazioni del piano raggiunto");
        }
    }

    // Grafici

    // grafico delle 24 ore: un punto per ogni misura, così come è arrivata
    private List<PuntoGraficoDto> misureUltime24h(Stazione stazione) {
        OffsetDateTime ventiquattroOreFa = OffsetDateTime.now().minusHours(24);
        List<Misura> misure = misuraRepository
                .findByIdStazioneAndDataRicezioneAfterOrderByDataRicezione(stazione.getIdStazione(), ventiquattroOreFa);

        List<PuntoGraficoDto> punti = new ArrayList<>();
        OffsetDateTime precedente = null;   // l'orario della misura di prima, per sapere in quante ore è caduta la pioggia
        for (Misura m : misure) {
            // le ore passate dalla misura di prima: di solito 1, ma con "Misura ora" può essere meno.
            // per la prima misura, o per due misure quasi attaccate (meno di 5 minuti), usiamo l'intervallo normale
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
                    null                       // le ore di pioggia hanno senso solo per un giorno intero
            ));
        }
        return punti;
    }

    // grafico a 7 o 30 giorni: un punto per giorno con le medie, che le calcola il database (AVG e GROUP BY)
    private List<PuntoGraficoDto> medieGiornaliere(Stazione stazione, int giorni) {
        // da quando partire: la mezzanotte italiana di (giorni - 1) giorni fa.
        // per esempio "7g" il 25/11 parte dalla mezzanotte del 19/11, quindi i giorni dal 19 al 25,
        // che sono 7 contando anche oggi
        LocalDate oggi = LocalDate.now(ROMA);
        OffsetDateTime da = oggi.minusDays(giorni - 1).atStartOfDay(ROMA).toOffsetDateTime();

        List<PuntoGraficoDto> punti = new ArrayList<>();
        for (MediaGiornaliera g : misuraRepository.medieGiornaliere(stazione.getIdStazione(), da)) {
            // il database ci dà il giorno come testo ("2026-11-25") e noi lo trasformiamo nella mezzanotte italiana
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
                    // il picco: la misura più piovosa del giorno divisa per la durata normale di un intervallo
                    forza(millimetri(stazione, g.getScattiMax()), oreIntervallo(stazione)),
                    g.getMisureConPioggia().intValue()
            ));
        }
        // un giorno senza misure (stazione spenta) nella lista proprio non c'è
        return punti;
    }

    // Pezzi usati dai metodi sopra

    // dall'email (che arriva dal cookie) troviamo l'utente
    private Utente utenteDaEmail(String email) {
        return utenteRepository.findByEmail(email)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "utente non trovato"));
    }

    // la stazione chiesta, ma solo se è di chi ha fatto il login, sennò 404.
    // 404 e non 403 apposta: con 403 diremmo "esiste ma non è tua", e daremmo un'informazione
    // a chi prova id a caso. Con 404 una stazione di un altro e una che non esiste sembrano uguali
    private Stazione stazioneDellUtente(String email, Long idStazione) {
        Utente utente = utenteDaEmail(email);
        return stazioneRepository.findByIdStazioneAndIdUtente(idStazione, utente.getIdUtente())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "stazione non trovata"));
    }

    // costruisce la carta di una stazione prendendo i pezzi dalle varie tabelle
    private CartaStazioneDto creaCarta(Stazione stazione) {
        Long id = stazione.getIdStazione();

        // l'ultima misura. orElse(null) vuol dire: se l'Optional è vuoto (ancora nessuna misura) metti null
        Misura ultima = misuraRepository.findFirstByIdStazioneOrderByDataRicezioneDesc(id).orElse(null);

        boolean offline = eOffline(stazione);

        // "sta piovendo" solo se la stazione è online e nell'ultimo invio il pluviometro ha contato qualcosa.
        // se è offline l'ultima misura potrebbe essere di giorni fa, e non vuol dire che piove adesso
        boolean staPiovendo = !offline && ultima != null && ultima.getScatti() > 0;

        // i nomi delle colture, tipo ["Olivo", "Mandorlo"]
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
                // il record si riempie in base alla posizione, quindi l'ordine deve essere lo stesso di CartaStazioneDto.
                // occhio a non scambiare latitudine e longitudine: sono tutte e due Double e Java compila lo stesso,
                // ma il pallino sulla mappa finirebbe dall'altra parte del mondo
                stazione.getLatitudine(),
                stazione.getLongitudine(),
                ultima
        );
    }

    // offline vuol dire nessun contatto (né heartbeat né dati) da più di 3 intervalli di misura.
    // non lo salviamo nel database ma lo calcoliamo ogni volta, perché una stazione spenta
    // non può certo mandare un messaggio per dire "sono offline"
    private boolean eOffline(Stazione stazione) {
        if (stazione.getUltimoContatto() == null) {
            return true;   // non ha mai mandato niente
        }
        // il (long) serve perché 3 × 3.600.000 ms in un int ci sta, ma con intervalli più lunghi si rischia di sforare il limite dell'int
        Duration limite = Duration.ofMillis((long) stazione.getIntervalloMisurazioneMs() * INTERVALLI_PER_OFFLINE);

        // per esempio se l'ultimo contatto è alle 10:00 e il limite è 3 ore, è offline se adesso è dopo le 13:00
        return stazione.getUltimoContatto().plus(limite).isBefore(OffsetDateTime.now());
    }

    // i mm di pioggia delle ultime 24 ore: la somma degli scatti per i mm di ogni scatto della stazione.
    // per esempio 2 scatti × 0.2794 fa 0.5588, che arrotondiamo a 0.6 mm (il pluviometro più preciso di così non è).
    // BigDecimal si moltiplica con multiply e non con *
    private BigDecimal pioggiaUltime24h(Stazione stazione) {
        OffsetDateTime ventiquattroOreFa = OffsetDateTime.now().minusHours(24);
        long scatti = misuraRepository.sommaScattiDopo(stazione.getIdStazione(), ventiquattroOreFa);
        return stazione.getMmPerScatto()
                .multiply(BigDecimal.valueOf(scatti))
                .setScale(1, RoundingMode.HALF_UP);   // una cifra dopo la virgola, arrotondando come a scuola
    }

    // i mm di pioggia per un punto del grafico, scatti per mm di uno scatto, con 2 cifre dopo la virgola.
    // 2 e non 1 come sulla carta perché il frontend poi somma i punti (le barre ora per ora),
    // e tanti piccoli arrotondamenti sommati darebbero un totale sbagliato
    private Double millimetri(Stazione stazione, long scatti) {
        return stazione.getMmPerScatto()
                .multiply(BigDecimal.valueOf(scatti))
                .setScale(2, RoundingMode.HALF_UP)
                .doubleValue();
    }

    // quanto dura un intervallo di misura normale, in ore (di default sono 3 600 000 ms, cioè 1 ora)
    private double oreIntervallo(Stazione stazione) {
        return stazione.getIntervalloMisurazioneMs() / 3_600_000.0;
    }

    // la forza della pioggia in mm all'ora: i millimetri caduti diviso le ore in cui sono caduti,
    // arrotondata a un decimale. Per esempio 2.5 mm in mezz'ora fanno 5.0 mm/h
    private Double forza(Double mm, double ore) {
        return BigDecimal.valueOf(mm / ore).setScale(1, RoundingMode.HALF_UP).doubleValue();
    }

    // trasforma un Integer in Double, ma se il sensore era guasto lascia null
    // (fare .doubleValue() su null darebbe NullPointerException)
    private Double decimale(Integer valore) {
        return valore == null ? null : valore.doubleValue();
    }

    // il nome del campo, oppure null se la stazione non sta in nessun campo
    private String nomeCampo(Long idCampo) {
        if (idCampo == null) {
            return null;
        }
        // .map(Campo::getNomeCampo): se nell'Optional c'è un campo, lo sostituisce col suo nome
        return campoRepository.findById(idCampo).map(Campo::getNomeCampo).orElse(null);
    }

    // le colture della stazione, intere con le soglie.
    // due passaggi: prima la tabella ponte, dove ci sono solo gli id, poi la tabella colture
    private List<Coltura> coltureDellaStazione(Long idStazione) {
        List<Long> idColture = new ArrayList<>();
        for (StazioneColtura riga : stazioneColturaRepository.findByIdStazione(idStazione)) {
            idColture.add(riga.getIdColtura());
        }
        // findAllById fa SELECT * FROM colture WHERE id_coltura IN (1, 4, ...), quindi una query sola per tutte
        return colturaRepository.findAllById(idColture);
    }
}
