package com.biosynq.backend.service;

import java.time.Duration;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import com.biosynq.backend.dto.RispostaAiDto;
import com.biosynq.backend.entity.Coltura;
import com.biosynq.backend.entity.Misura;
import com.biosynq.backend.entity.Piano;
import com.biosynq.backend.entity.Stazione;
import com.biosynq.backend.entity.StazioneColtura;
import com.biosynq.backend.entity.Suggerimento;
import com.biosynq.backend.entity.Utente;
import com.biosynq.backend.repository.AbbonamentoRepository;
import com.biosynq.backend.repository.ColturaRepository;
import com.biosynq.backend.repository.MisuraRepository;
import com.biosynq.backend.repository.PianoRepository;
import com.biosynq.backend.repository.StazioneColturaRepository;
import com.biosynq.backend.repository.StazioneRepository;
import com.biosynq.backend.repository.SuggerimentoRepository;
import com.biosynq.backend.repository.UtenteRepository;
import com.biosynq.backend.service.StatoService.RisultatoStato;

import tools.jackson.databind.ObjectMapper;

// Il "cervello" dell'AI (tabella "suggerimenti"). Decide quando chiamare l'LLM (Requisito AI-1: solo alla 3ª lettura critica + cooldown; Requisito AI-2: limite giornaliero del piano),
// costruisce il prompt da inviare a Gemini (RF AI-3), e gestisce il fallback sull'ultimo consiglio salvato se Gemini non risponde (Requisito AI-4).
@Service
public class SuggerimentoService {

    // Il fuso orario italiano: serve per calcolare correttamente la mezzanotte di oggi per il conteggio giornaliero.
    private static final ZoneId ROMA = ZoneId.of("Europe/Rome");

    // Una stazione è considerata offline se non si fa sentire da più di 3 intervalli di misura (stessa regola D4 di StazioneWebService).
    private static final int INTERVALLI_PER_OFFLINE = 3;

    // Tempo minimo di cooldown tra due analisi automatiche consecutive (Requisito AI-1)
    // per evitare di interrogare l'LLM a ogni pacchetto dati quando l'anomalia persiste.
    private static final int ORE_COOLDOWN_AUTOMATICA = 24;

    // Numero massimo di analisi MANUALI giornaliere di default, usato come paracadute se l'utente non ha ancora un abbonamento attivo nel DB.
    private static final int MAX_ANALISI_MANUALI_GIORNALIERE = 3;

    private final SuggerimentoRepository suggerimentoRepository;
    private final StazioneRepository stazioneRepository;
    private final StazioneColturaRepository stazioneColturaRepository;
    private final ColturaRepository colturaRepository;
    private final MisuraRepository misuraRepository;
    private final UtenteRepository utenteRepository;
    private final AbbonamentoRepository abbonamentoRepository;
    private final PianoRepository pianoRepository;
    private final StatoService statoService;
    private final LlmClient llmClient;
    private final ObjectMapper objectMapper;

    // Costruttore con iniezione delle dipendenze
    public SuggerimentoService(SuggerimentoRepository suggerimentoRepository,
                               StazioneRepository stazioneRepository,
                               StazioneColturaRepository stazioneColturaRepository,
                               ColturaRepository colturaRepository,
                               MisuraRepository misuraRepository,
                               UtenteRepository utenteRepository,
                               AbbonamentoRepository abbonamentoRepository,
                               PianoRepository pianoRepository,
                               StatoService statoService,
                               LlmClient llmClient,
                               ObjectMapper objectMapper) {
        this.suggerimentoRepository = suggerimentoRepository;
        this.stazioneRepository = stazioneRepository;
        this.stazioneColturaRepository = stazioneColturaRepository;
        this.colturaRepository = colturaRepository;
        this.misuraRepository = misuraRepository;
        this.utenteRepository = utenteRepository;
        this.abbonamentoRepository = abbonamentoRepository;
        this.pianoRepository = pianoRepository;
        this.statoService = statoService;
        this.llmClient = llmClient;
        this.objectMapper = objectMapper;
    }

    // 1) Restituisce lo storico dei suggerimenti di una stazione (solo se la stazione appartiene all'utente che fa la richiesta).
    public List<Suggerimento> storicoDellaStazione(String idUtente, Long idStazione) {
        Stazione stazione = stazioneDellUtente(idUtente, idStazione); // 404 se la stazione non esiste o non appartiene all'utente
        return suggerimentoRepository.findByIdStazioneOrderByDataCreazioneDesc(stazione.getIdStazione());
    }

    // 2) L'utente richiede l'analisi manuale ("Chiedi un consiglio").
    //    Controlla che la stazione sia online e che non sia stato superato il limite giornaliero del piano.
    public Suggerimento richiediAnalisiManuale(String idUtente, Long idStazione) {

        // Controllo che la stazione appartenga all'utente
        Stazione stazione = stazioneDellUtente(idUtente, idStazione);

        // Blocco backend per stazione offline: non permettiamo analisi manuali se la stazione non comunica
        // (stessa regola del bottone disabilitato sul sito, così nessuno può aggirarlo chiamando l'API direttamente).
        if (eOffline(stazione)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "La stazione è offline: impossibile richiedere un'analisi AI finché non torna online.");
        }

        // Calcola mezzanotte di oggi in ora italiana
        OffsetDateTime inizioGiornata = LocalDate.now(ROMA).atStartOfDay(ROMA).toOffsetDateTime();

        // Controlla il numero di analisi manuali richieste nel giorno corrente rispetto al limite del piano dell'utente
        long analisiFatteOggi = suggerimentoRepository.countByIdStazioneAndTipoAnalisiAndDataCreazioneAfter(stazione.getIdStazione(), "MANUALE", inizioGiornata);
        int limiteGiornaliero = limiteGiornalieroUtente(stazione.getIdUtente());

        if (analisiFatteOggi >= limiteGiornaliero) {
            // Se il limite giornaliero è stato raggiunto, lancia un'eccezione con codice HTTP 429 (Too Many Requests)
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS, "Limite giornaliero di analisi manuali raggiunto (" + limiteGiornaliero + ")");
        }

        Misura ultimaMisura = misuraRepository.findFirstByIdStazioneOrderByDataRicezioneDesc(stazione.getIdStazione())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "Nessuna misura disponibile per la stazione: impossibile eseguire un'analisi AI."));

        List<Coltura> colture = colturaDellaStazione(stazione.getIdStazione());

        // Esegue l'analisi con Gemini (LLM) e salva il suggerimento nel database come "MANUALE"
        return eseguiAnalisiAi(stazione, ultimaMisura, colture, "MANUALE");
    }

    // =====================================================================
    // ANALISI AUTOMATICA (Requisito AI-1)
    // =====================================================================

    // 3) ANALISI AUTOMATICA: viene chiamato quando arriva una nuova misura dalla stazione.
    //    Parte solo alla 3ª lettura di allerta consecutiva (uguale o peggiorativa) e rispetta il cooldown.
    //    È void perché gira in background (@Async) e salva direttamente il consiglio nel database senza bloccare l'ESP32.
    @Async
    public void analisiAutomatica(Stazione stazione, Misura misura) {

        List<Coltura> colture = colturaDellaStazione(stazione.getIdStazione());
        RisultatoStato risultato = statoService.statoStazione(misura, colture);
        String statoAttuale = risultato.stato();
        int gravita3 = gravitaAllerta(statoAttuale);

        // Filtro 1: con VERDE o SCONOSCIUTO (gravità 0) il conteggio torna a 0 → nessuna analisi automatica.
        if (gravita3 == 0) {
            return;
        }

        // Filtro 1-bis (Regola delle 3 letture di allerta consecutive, decisa il 30/11):
        // Cerchiamo nel DB le 2 misure ricevute PRIMA di quella appena arrivata (data_ricezione < misura.getDataRicezione()):
        // - precedenti.get(0) è la penultima lettura (M2)
        // - precedenti.get(1) è la terzultima lettura (M1)
        // Ordine cronologico delle 3 letture: M1 (terzultima) -> M2 (penultima) -> M3 (appena arrivata).
        // Regole del conteggio:
        // - con VERDE / SCONOSCIUTO (gravità 0) il conto torna a 0;
        // - se migliora (ROSSO -> GIALLO, cioè la gravità scende da 2 a 1) il conto riparte da 1;
        // - se il colore resta uguale o peggiora (GIALLO -> ROSSO) il conto continua.
        List<Misura> precedenti = misuraRepository.findTop2ByIdStazioneAndDataRicezioneBeforeOrderByDataRicezioneDesc(stazione.getIdStazione(), misura.getDataRicezione());
        if (precedenti.size() < 2) {
            return; // Non ci sono ancora 2 letture precedenti nel DB: impossibile essere alla 3ª lettura consecutiva.
        }

        int gravita2 = gravitaAllerta(statoService.statoStazione(precedenti.get(0), colture).stato()); // Penultima (M2)
        int gravita1 = gravitaAllerta(statoService.statoStazione(precedenti.get(1), colture).stato()); // Terzultima (M1)

        // Il conto su M3 è arrivato almeno a 3 se e solo se:
        // M1 era già in allerta (>= 1), da M1 a M2 non è migliorata (gravita2 >= gravita1) e da M2 a M3 non è migliorata (gravita3 >= gravita2).
        if (gravita1 < 1 || gravita2 < gravita1 || gravita3 < gravita2) {
            return;
        }

        // Filtro 2 (Cooldown intelligente): controlliamo l'ultima analisi AUTOMATICA di questa stazione.
        // Durante le 24 ore di cooldown blocchiamo l'esecuzione per consumare meno chiamate all'AI
        // (sia se lo stato è rimasto uguale, sia se è migliorato da ROSSO a GIALLO).
        // L'unica eccezione che scavalca il cooldown è il PEGGIORAMENTO da GIALLO a ROSSO!
        Optional<Suggerimento> ultimaAnalisiAutomatica = suggerimentoRepository.findFirstByIdStazioneAndTipoAnalisiOrderByDataCreazioneDesc(stazione.getIdStazione(), "AUTOMATICA");

        if (ultimaAnalisiAutomatica.isPresent()) {
            Suggerimento precedente = ultimaAnalisiAutomatica.get();
            OffsetDateTime fineCooldown = precedente.getDataCreazione().plusHours(ORE_COOLDOWN_AUTOMATICA);
            boolean ancoraInCooldown = OffsetDateTime.now().isBefore(fineCooldown);

            // Leggiamo lo stato dell'ultima analisi automatica dal JSONB (usando objectMapper.readTree).
            String statoPrecedente = estraiStatoDaJson(precedente.getParametriPassati());
            boolean peggiorataDaGialloARosso = "GIALLO".equals(statoPrecedente) && "ROSSO".equals(statoAttuale);

            if (ancoraInCooldown && !peggiorataDaGialloARosso) {
                return;
            }
        }

        // Chiama Gemini e salva il nuovo suggerimento automatico nel database.
        eseguiAnalisiAi(stazione, misura, colture, "AUTOMATICA");
    }

    // =====================================================================
    // CUORE DELL'ANALISI AI: PROMPT (AI-3) + CHIAMATA LLM + FALLBACK (AI-4)
    // =====================================================================

    // Costruisce systemInstruction e promptDati, interroga l'LLM tramite LlmClient, salva il Suggerimento nel DB
    // e applica il Fallback (Requisito AI-4) se il servizio AI non è raggiungibile o i token sono esauriti.
    private Suggerimento eseguiAnalisiAi(Stazione stazione, Misura misura, List<Coltura> colture, String tipoAnalisi) {

        RisultatoStato risultatoStato = statoService.statoStazione(misura, colture);
        PioggiaRecente pioggia = pioggiaRecente(stazione);   // la calcoliamo una volta sola e la usiamo sia nel prompt sia nei dati salvati
        String jsonParametri = costruisciJsonParametri(misura, colture, risultatoStato, pioggia);
        String systemInstruction = getSystemInstruction();
        String promptDati = costruisciPromptDati(stazione, misura, colture, risultatoStato, tipoAnalisi, pioggia);

        try {
            // 1) Tenta la chiamata all'LLM passando separatamente le regole di sistema e i dati della stazione (RNF-7).
            RispostaAiDto rispostaAi = llmClient.generaConsiglio(systemInstruction, promptDati);

            // 2) Allineiamo rigorosamente anche lato Java l'urgenza allo stato calcolato dal backend,
            //    così è impossibile avere discrepanze (es. stato ROSSO con urgenza ATTENZIONE).
            String urgenzaAllineata = switch (risultatoStato.stato()) {
                case "ROSSO" -> "PERICOLO";
                case "GIALLO" -> "ATTENZIONE";
                case "VERDE" -> "INFO";
                default -> rispostaAi.getUrgenza(); // Se SCONOSCIUTO (es. stazione ancora senza colture), teniamo quella scelta dall'AI
            };

            // 3) Se la chiamata ha successo, crea e salva il nuovo Suggerimento nella tabella "suggerimenti".
            Suggerimento nuovo = new Suggerimento();
            nuovo.setIdStazione(stazione.getIdStazione());
            nuovo.setTipoAnalisi(tipoAnalisi);
            nuovo.setUrgenza(urgenzaAllineata);
            nuovo.setTitolo(rispostaAi.getTitolo());
            nuovo.setTesto(rispostaAi.getTesto());
            nuovo.setParametriPassati(jsonParametri);
            nuovo.setLetta(false);

            return suggerimentoRepository.save(nuovo);

        } catch (Exception e) {
            // 4) FALLBACK (Requisito AI-4): se Gemini non risponde (es. 503 sovraccarico, timeout, token esauriti),
            //    non facciamo crashare l'applicazione ma restituiamo l'ultimo consiglio salvato per questa stazione.
            //    Prima però scriviamo il motivo nel log (su Render si legge alla voce Logs), sennò il guasto non lo vede nessuno.
            org.slf4j.LoggerFactory.getLogger(SuggerimentoService.class).warn("Gemini non disponibile (stazione {}, analisi {}): {}", stazione.getIdStazione(), tipoAnalisi, e.getMessage());
            return suggerimentoRepository
                    .findFirstByIdStazioneOrderByDataCreazioneDesc(stazione.getIdStazione())
                    .orElseGet(() -> creaSuggerimentoFallbackDefault(stazione, risultatoStato, tipoAnalisi, jsonParametri));
        }
    }

    // Istruzioni fisse di sistema ("system_instruction"): definiscono il ruolo di agronomo senior,
    // lo stile tecnico privo di preamboli, l'analisi dei parametri e della pioggia e i vincoli sull'uso dell'NPK stimato.
    // Ho tolto il riepilogo dei valori perché l'utente li vede già nella pagina, e la pioggia e i consigli
    // vengono presentati come indicativi, come avevamo scritto nel PDF (§6.3)
    private String getSystemInstruction() {
        return """
                Sei un agronomo senior specializzato in agricoltura di precisione e chimica del suolo per il sistema Biosynq.
                Ricevi le ultime misure di una stazione, la pioggia recente e le soglie delle colture: il tuo compito è dire all'agricoltore cosa fare.

                REGOLE TASSATIVE DI STILE E CONTENUTO:
                - Usa un linguaggio tecnico, asciutto e operativo. Vietati saluti, preamboli o frasi di circostanza.
                - L'utente vede già tutti i valori dei sensori nella pagina: NON riepilogarli e non ripetere le soglie. Nomina il parametro che causa il problema (es. "umidità del suolo troppo alta") e usa un numero solo quando serve a spiegare un'azione (es. "irrigare finché l'umidità non torna sopra il 15%").
                - Valuta l'impatto dei parametri fuori norma (umidità e temperatura di suolo e aria, pH, conducibilità elettrica EC) sull'assimilabilità dei nutrienti (N, P, K) e sullo stato della pianta.
                - Valuta l'effetto della pioggia recente: quantità e forza dicono se l'acqua è stata assorbita dal terreno o è scivolata via, se c'è rischio di dilavamento dei nutrienti, ristagno, erosione o danni meccanici a foglie, fiori e frutti. Pioggia forte (oltre 10 mm/h) o nubifragio (oltre 30 mm/h) = rischio alto. Considera cosa comporta per irrigazione, concimazione e lavori in campo (es. terreno impraticabile, concime da rimandare o da ripetere perché dilavato).
                - IMPEGNO TASSATIVO SULL'NPK: i valori NPK (Azoto, Fosforo, Potassio) misurati dalla sonda sono puramente stimati e indicativi; NON consigliare MAI concimi o fertilizzanti basandoti solo sui valori NPK.
                - Se è necessaria una correzione o concimazione (giustificata da pH, conducibilità elettrica EC, pioggia o anomalie confermate degli altri parametri), indica il nome tecnico/specifico/commerciale del concime o ammendante (es. solfato ammonico, nitrato di calcio, chelato di ferro, zolfo elementare), la titolazione/formulazione indicativa, la modalità e il momento dell'intervento. Presenta prodotti e dosi come indicativi, da verificare con un'analisi del terreno o un agronomo. Se i parametri sono ottimali, scrivi esplicitamente che non serve concimazione.
                - Allinea rigorosamente il campo "urgenza" allo stato calcolato dal sistema (VERDE -> INFO, GIALLO -> ATTENZIONE, ROSSO -> PERICOLO).
                - Rispetta tassativamente i limiti di lunghezza indicati nello schema JSON.
                """;
    }

    // Costruisce il prompt dinamico ("contents") contenente esclusivamente i valori numerici della misurazione
    // e le soglie ideali delle colture associate alla stazione (Requisito AI-3 di spiegabilità).
    private String costruisciPromptDati(Stazione stazione, Misura misura, List<Coltura> colture,
                                        RisultatoStato risultatoStato, String tipoAnalisi, PioggiaRecente pioggia) {

        StringBuilder sb = new StringBuilder();
        sb.append("Tipo analisi: ").append(tipoAnalisi)
          .append(" | Stazione: ").append(stazione.getNome() != null ? stazione.getNome() : "ID " + stazione.getIdStazione())
          .append(" | Stato sistema: ").append(risultatoStato.stato());
        if (risultatoStato.causa() != null) {
            sb.append(" (Causa: ").append(risultatoStato.causa()).append(")");
        }
        sb.append("\n\nSENSORI ATTUALI:\n")
          .append("- Aria: Temp=").append(misura.getTemperaturaAria()).append(" °C, Umidità=").append(misura.getUmiditaAria()).append("%\n")
          .append("- Suolo: Temp=").append(misura.getTemperaturaSuolo()).append(" °C, Umidità=").append(misura.getUmiditaSuolo()).append("%\n")
          .append("- Chimica suolo: pH=").append(misura.getPhSuolo()).append(", EC=").append(misura.getEcSuolo()).append(" µS/cm\n")
          .append("- Stima sonda NPK (indicativa): N=").append(misura.getAzoto()).append(" mg/kg, ")
          .append("P=").append(misura.getFosforo()).append(" mg/kg, ")
          .append("K=").append(misura.getPotassio()).append(" mg/kg\n\n");

        // la pioggia recente serve all'AI per ragionare su nutrienti dilavati, ristagni e danni a foglie e frutti
        sb.append("PIOGGIA RECENTE:\n");
        if (pioggia.mm24h() > 0) {
            sb.append("- Ultime 24 ore: ").append(pioggia.mm24h()).append(" mm, caduti in ")
              .append(pioggia.ore24h()).append(pioggia.ore24h() == 1 ? " ora" : " ore")
              .append("; ora più forte ").append(pioggia.forzaMax24h()).append(" mm/h (")
              .append(classeForza(pioggia.forzaMax24h())).append(")\n");
        } else {
            sb.append("- Ultime 24 ore: nessuna pioggia\n");
        }
        sb.append("- Ultimi 7 giorni: ").append(pioggia.mm7g()).append(" mm\n\n");

        if (colture.isEmpty()) {
            sb.append("COLTURE: nessuna coltura associata.\n");
        } else {
            sb.append("SOGLIE COLTURE ASSOCIATE:\n");
            for (Coltura c : colture) {
                sb.append("- ").append(c.getNomeColtura())
                  .append(": Umidità suolo ").append(c.getUmidSuoloMin()).append("-").append(c.getUmidSuoloMax()).append("%, ")
                  .append("pH ").append(c.getPhMin()).append("-").append(c.getPhMax()).append(", ")
                  .append("Temp aria ").append(c.getTempAriaMin()).append("-").append(c.getTempAriaMax()).append(" °C, ")
                  .append("Gelo <= ").append(c.getTempGelo()).append(" °C.\n");
            }
        }

        return sb.toString();
    }

    // Pioggia recente: i dati sulla pioggia da passare all'AI (questa parte l'ho aggiunta io)

    // mm24h è la pioggia delle ultime 24 ore, ore24h in quante misure è caduta (più o meno le ore),
    // forzaMax24h l'ora in cui ha piovuto più forte in mm/h, mm7g la pioggia degli ultimi 7 giorni (per il dilavamento)
    private record PioggiaRecente(double mm24h, int ore24h, double forzaMax24h, double mm7g) {}

    // funziona come il grafico della pioggia del sito (in StazioneWebService):
    // la forza di una misura sono i suoi mm divisi per le ore passate dalla misura di prima.
    // se la stazione non ha mm per scatto o intervallo usiamo quelli normali (0.2794 mm e 1 ora)
    private PioggiaRecente pioggiaRecente(Stazione stazione) {
        double mmPerScatto = stazione.getMmPerScatto() != null ? stazione.getMmPerScatto().doubleValue() : 0.2794;
        double oreIntervallo = stazione.getIntervalloMisurazioneMs() != null
                ? stazione.getIntervalloMisurazioneMs() / 3_600_000.0 : 1.0;
        OffsetDateTime adesso = OffsetDateTime.now();

        List<Misura> ultime24h = misuraRepository
                .findByIdStazioneAndDataRicezioneAfterOrderByDataRicezione(stazione.getIdStazione(), adesso.minusHours(24));
        double mm24h = 0;
        int ore24h = 0;
        double forzaMax = 0;
        OffsetDateTime precedente = null;
        for (Misura m : ultime24h) {
            double ore = oreIntervallo;
            if (precedente != null) {
                long minuti = Duration.between(precedente, m.getDataRicezione()).toMinutes();
                if (minuti >= 5) {
                    ore = minuti / 60.0;
                }
            }
            precedente = m.getDataRicezione();
            int scatti = m.getScatti() != null ? m.getScatti() : 0;
            if (scatti > 0) {
                double mm = scatti * mmPerScatto;
                mm24h += mm;
                ore24h++;
                forzaMax = Math.max(forzaMax, mm / ore);
            }
        }
        double mm7g = misuraRepository.sommaScattiDopo(stazione.getIdStazione(), adesso.minusDays(7)) * mmPerScatto;

        return new PioggiaRecente(unDecimale(mm24h), ore24h, unDecimale(forzaMax), unDecimale(mm7g));
    }

    // le stesse fasce del grafico del sito (GraficoStorico.jsx), se si cambiano lì vanno cambiate anche qui
    private String classeForza(double mmOra) {
        if (mmOra < 4) return "debole";
        if (mmOra < 10) return "moderata";
        if (mmOra < 30) return "forte";
        return "nubifragio";
    }

    private double unDecimale(double valore) {
        return Math.round(valore * 10) / 10.0;
    }

    // Costruisce la stringa JSON da salvare nella colonna "parametri_passati" (JSONB) della tabella "suggerimenti".
    // Fotografa i valori esatti dei sensori e delle colture usati per generare questo consiglio (Requisito AI-3).
    private String costruisciJsonParametri(Misura misura, List<Coltura> colture, RisultatoStato risultatoStato,
                                           PioggiaRecente pioggia) {
        Map<String, Object> dati = new LinkedHashMap<>();
        dati.put("statoCalcolato", risultatoStato.stato());
        dati.put("causaStato", risultatoStato.causa());
        dati.put("temperaturaAria", misura.getTemperaturaAria());
        dati.put("umiditaAria", misura.getUmiditaAria());
        dati.put("temperaturaSuolo", misura.getTemperaturaSuolo());
        dati.put("umiditaSuolo", misura.getUmiditaSuolo());
        dati.put("phSuolo", misura.getPhSuolo());
        dati.put("ecSuolo", misura.getEcSuolo());
        dati.put("azoto", misura.getAzoto());
        dati.put("fosforo", misura.getFosforo());
        dati.put("potassio", misura.getPotassio());
        // la pioggia che abbiamo passato all'AI, il sito la fa vedere tra i "dati usati" sotto il consiglio
        dati.put("pioggia24hMm", pioggia.mm24h());
        dati.put("pioggiaForzaMax", pioggia.forzaMax24h());
        dati.put("pioggia7gMm", pioggia.mm7g());

        List<String> nomiColture = new ArrayList<>();
        for (Coltura c : colture) {
            nomiColture.add(c.getNomeColtura());
        }
        dati.put("colture", nomiColture);

        try {
            return objectMapper.writeValueAsString(dati);
        } catch (Exception e) {
            return "{}";
        }
    }

    // Legge il valore di "statoCalcolato" dal JSON salvato nella colonna JSONB "parametri_passati".
    private String estraiStatoDaJson(String jsonParametri) {
        if (jsonParametri == null || jsonParametri.isBlank()) {
            return "";
        }
        try {
            return objectMapper.readTree(jsonParametri).path("statoCalcolato").asString();
        } catch (Exception e) {
            return "";
        }
    }

    // Fallback di ultima istanza (Requisito AI-4): usato solo nel caso rarissimo in cui Gemini non risponda
    // e nel database non esista ancora NESSUN suggerimento precedente per questa stazione.
    private Suggerimento creaSuggerimentoFallbackDefault(Stazione stazione, RisultatoStato risultatoStato,
                                                         String tipoAnalisi, String jsonParametri) {
        Suggerimento fallback = new Suggerimento();
        fallback.setIdStazione(stazione.getIdStazione());
        fallback.setTipoAnalisi(tipoAnalisi);

        // Sceglie l'urgenza in base al colore calcolato da StatoService
        String urgenza = switch (risultatoStato.stato()) {
            case "ROSSO" -> "PERICOLO";
            case "GIALLO" -> "ATTENZIONE";
            default -> "INFO";
        };
        fallback.setUrgenza(urgenza);
        fallback.setTitolo("Servizio AI temporaneamente non disponibile");
        fallback.setTesto(risultatoStato.causa() != null
                ? "Rilevata anomalia dalle soglie agronomiche: " + risultatoStato.causa() + ". Riprova più tardi per il consiglio dettagliato dell'AI."
                : "I parametri rilevati sono nella norma. Il servizio di analisi AI approfondita non è al momento raggiungibile.");
        fallback.setParametriPassati(jsonParametri);
        fallback.setLetta(false);
        return fallback;
    }

    // =====================================================================
    // METODI DI SUPPORTO (Isolamento utenti, offline, gravità, colture e limiti piano)
    // =====================================================================

    // Restituisce quante analisi manuali al giorno può chiedere l'utente per ogni stazione (Requisito AI-2).
    // Legge "max_analisi_ai" dal Piano collegato all'abbonamento ATTIVO dell'utente (es. Free o Pro).
    // Se l'utente non ha ancora un abbonamento attivo nel database, usa il valore di default (3).
    public int limiteGiornalieroUtente(Long idUtente) {
        return abbonamentoRepository.findByIdUtenteAndStato(idUtente, "ATTIVO")
                .flatMap(abbonamento -> pianoRepository.findById(abbonamento.getIdPiano()))
                .map(Piano::getMaxAnalisiAi)
                .orElse(MAX_ANALISI_MANUALI_GIORNALIERE);
    }

    // Verifica se la stazione è offline: nessun contatto (heartbeat o dati) da più di 3 intervalli di misura
    // (stessa regola D4 usata in StazioneWebService).
    private boolean eOffline(Stazione stazione) {
        if (stazione.getUltimoContatto() == null) {
            return true;
        }
        Duration limite = Duration.ofMillis((long) stazione.getIntervalloMisurazioneMs() * INTERVALLI_PER_OFFLINE);
        return stazione.getUltimoContatto().plus(limite).isBefore(OffsetDateTime.now());
    }

    // Traduce il colore di stato in un livello numerico di allerta per la regola delle 3 letture consecutive:
    // ROSSO = 2, GIALLO = 1, VERDE o SCONOSCIUTO = 0 (nessuna allerta).
    private int gravitaAllerta(String stato) {
        if ("ROSSO".equals(stato)) {
            return 2;
        }
        if ("GIALLO".equals(stato)) {
            return 1;
        }
        return 0;
    }

    // Trova la stazione richiesta SOLO se appartiene all'utente loggato (identificato dall'email del cookie).
    // Altrimenti lancia 404 Not Found (isolamento tra utenti).
    private Stazione stazioneDellUtente(String email, Long idStazione) {
        Utente utente = utenteRepository.findByEmail(email)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Utente non trovato"));

        return stazioneRepository.findByIdStazioneAndIdUtente(idStazione, utente.getIdUtente())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Stazione non trovata"));
    }

    // Recupera tutte le colture (con le relative soglie) associate a una stazione tramite la tabella ponte "stazioni_colture".
    private List<Coltura> colturaDellaStazione(Long idStazione) {
        List<Long> idColture = new ArrayList<>();
        for (StazioneColtura riga : stazioneColturaRepository.findByIdStazione(idStazione)) {
            idColture.add(riga.getIdColtura());
        }
        return colturaRepository.findAllById(idColture);
    }

}