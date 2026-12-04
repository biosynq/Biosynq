package com.biosynq.backend.service;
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
import com.biosynq.backend.entity.Stazione;
import com.biosynq.backend.entity.StazioneColtura;
import com.biosynq.backend.entity.Suggerimento;
import com.biosynq.backend.entity.Utente;
import com.biosynq.backend.repository.ColturaRepository;
import com.biosynq.backend.repository.MisuraRepository;
import com.biosynq.backend.repository.StazioneColturaRepository;
import com.biosynq.backend.repository.StazioneRepository;
import com.biosynq.backend.repository.SuggerimentoRepository;
import com.biosynq.backend.repository.UtenteRepository;
import com.biosynq.backend.service.StatoService.RisultatoStato;

import tools.jackson.databind.ObjectMapper;

// Il "cervello" dell'AI(tabella "suggerimenti"). Decide quando chiamare l'LLM(Requisito AI-1: solo se critico + cooldown; Requisito AI-2: limite giornaliero manuale).
// costruisce il prompt da inviare a Gemini(RF AI-3), gestisce il fallback sull'ultimo consiglio salvato se Gemini non risponde (Requisito AI-4).
@Service
public class SuggerimentoService {
    
    //IL fuso orario italiano: serve per calcolare correttamente la mezzanotte di oggi, che è il limite per il conteggio delle analisi manuali giornaliere.
    private static final ZoneId ROMA = ZoneId.of("Europe/Rome");

    // tempo minimo di cooldown tra due analisi automatiche consecutive (Requisito AI-1)
    // per evitare di interrogare l'LLM a ogni pacchetto dati quando l'anomalia persiste.
    private static final int ORE_COOLDOWN_AUTOMATICA = 24;

    // numero massimo di analisi MANUALI richiedibili in un giorno (Requisito AI-2)
    private static final int MAX_ANALISI_MANUALI_GIORNALIERE = 3;

    private final SuggerimentoRepository suggerimentoRepository;
    private final StazioneRepository stazioneRepository;
    private final StazioneColturaRepository stazioneColturaRepository;
    private final ColturaRepository colturaRepository;
    private final MisuraRepository misuraRepository;
    private final UtenteRepository utenteRepository;
    private final StatoService statoService;
    private final LlmClient llmClient;
    private final ObjectMapper objectMapper;


    //costruttore
    public SuggerimentoService(SuggerimentoRepository suggerimentoRepository,
                               StazioneRepository stazioneRepository,
                               StazioneColturaRepository stazioneColturaRepository,
                               ColturaRepository colturaRepository,
                               MisuraRepository misuraRepository,
                               UtenteRepository utenteRepository,
                               StatoService statoService,
                               LlmClient llmClient,
                               ObjectMapper objectMapper) {
        this.suggerimentoRepository = suggerimentoRepository;
        this.stazioneRepository = stazioneRepository;
        this.stazioneColturaRepository = stazioneColturaRepository;
        this.colturaRepository = colturaRepository;
        this.misuraRepository = misuraRepository;
        this.utenteRepository = utenteRepository;
        this.statoService = statoService;
        this.llmClient = llmClient;
        this.objectMapper = objectMapper;
    }

    // 1) restituisce lo storico dei suggerimenti di una stazione(solo se la stazione appartiene all'utente che fa la richiesta)
    public List<Suggerimento> storicoDellaStazione(String idUtente, Long idStazione) {
        Stazione stazione = stazioneDellUtente(idUtente, idStazione);
        //404 se la stazione non esiste o non appartiene all'utente
        return suggerimentoRepository.findByIdStazioneOrderByDataCreazioneDesc(stazione.getIdStazione());
    }

    // 2) l'utente richiede l'analisi manuale. Controllo del limite giornaliero.
    public Suggerimento richiediAnalisiManuale(String idUtente, Long idStazione) {
        
        // Controllo che la stazione appartenga all'utente
        Stazione stazione = stazioneDellUtente(idUtente, idStazione);
        
        // Calcola mezzanotte di oggi in ora italiana
        OffsetDateTime inizioGiornata = LocalDate.now(ROMA).atStartOfDay(ROMA).toOffsetDateTime();
        
        // Controlla il numero di analisi manuali richieste nel giorno corrente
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
// ANALISI AUTOMATICA: forse da eliminare

    // 3) ANALISI AUTOMATICA: viene chiamato quando arriva una nuova misura dalla stazione, parte solo se lo stato è critico 
    // e supera il controllo del cooldown.
    // È void perché gira in background (@Async) e salva direttamente il consiglio nel database senza bloccare l'ESP32.
    @Async
    public void analisiAutomatica(Stazione stazione, Misura misura){

        List<Coltura> colture = colturaDellaStazione(stazione.getIdStazione());
        RisultatoStato risultato = statoService.statoStazione(misura, colture);
        String statoAttuale = risultato.stato();

        // Filtro 1: stato Verde o SCONOSCIUTO → non serve fare l'analisi automatica (return; esce subito dal metodo void)
        if (!"GIALLO".equals(statoAttuale) && !"ROSSO".equals(statoAttuale)) {
            return;
        }

        // Filtro 1-bis (Conferma su 2 misure consecutive): per evitare falsi allarmi dovuti a uno sbalzo isolato del sensore,
        // l'analisi parte solo se anche la misura immediatamente precedente aveva lo stesso stato critico
        // (2 misure GIALLE di fila per il GIALLO, oppure 2 misure ROSSE di fila per il ROSSO).
        // Cerchiamo tra le ultime 2 misure del DB la prima che ha id_misura diverso da quella appena arrivata:
        // così siamo sicuri al 100% di prendere SEMPRE la penultima misura vera (anche con @Async)!
        List<Misura> ultimeDueMisure = misuraRepository.findTop2ByIdStazioneOrderByDataRicezioneDesc(stazione.getIdStazione());
        Misura penultimaMisura = null;
        for (Misura m : ultimeDueMisure) {
            if (!m.getIdMisura().equals(misura.getIdMisura())) {
                penultimaMisura = m;
                break;
            }
        }
        if (penultimaMisura == null) {
            return; // C'è solo 1 misura nel DB: aspettiamo la seconda lettura per confermare l'anomalia.
        }
        String statoPenultimaMisura = statoService.statoStazione(penultimaMisura, colture).stato();
        if (!statoAttuale.equals(statoPenultimaMisura)) {
            return; // È solo la 1ª misura in questo stato (es. appena passata da VERDE a GIALLO o da GIALLO a ROSSO): aspettiamo la 2ª consecutiva.
        }

        // Filtro 2 (Cooldown intelligente): controlliamo l'ultima analisi AUTOMATICA di questa stazione.
        // Durante le 24 ore di cooldown blocchiamo l'esecuzione per consumare meno chiamate all'AI
        // (sia se lo stato è rimasto uguale, sia se è migliorato da ROSSO a GIALLO).
        // L'unica eccezione che scavalca il cooldown è il PEGGIORAMENTO da GIALLO a ROSSO!
        Optional<Suggerimento> ultimaAnalisiAutomatica = suggerimentoRepository.findFirstByIdStazioneAndTipoAnalisiOrderByDataCreazioneDesc(stazione.getIdStazione(), "AUTOMATICA");

        if(ultimaAnalisiAutomatica.isPresent()){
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
        String jsonParametri = costruisciJsonParametri(misura, colture, risultatoStato);
        String systemInstruction = getSystemInstruction();
        String promptDati = costruisciPromptDati(stazione, misura, colture, risultatoStato, tipoAnalisi);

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
            return suggerimentoRepository
                    .findFirstByIdStazioneOrderByDataCreazioneDesc(stazione.getIdStazione())
                    .orElseGet(() -> creaSuggerimentoFallbackDefault(stazione, risultatoStato, tipoAnalisi, jsonParametri));
        }
    }

    // Istruzioni fisse di sistema ("system_instruction"): definiscono il ruolo di agronomo senior,
    // lo stile tecnico privo di preamboli, l'analisi chimica (pH/EC su NPK) e l'obbligo di indicare concimi specifici.
    private String getSystemInstruction() {
        return """
                Sei un agronomo senior specializzato in agricoltura di precisione e chimica del suolo per il sistema Biosynq.
                Analizza i parametri ambientali e del terreno ricevuti confrontandoli con le soglie della coltura.

                REGOLE TASSATIVE DI STILE E CONTENUTO:
                - Usa un linguaggio tecnico, asciutto e operativo. Vietati saluti, preamboli o frasi di circostanza.
                - Cita sempre i valori numerici rilevati e le soglie superate.
                - Valuta esplicitamente l'impatto del pH rilevato sull'assimilabilità dei nutrienti (N, P, K).
                - Se è necessaria una correzione o concimazione, indica sempre il nome tecnico/specifico/commerciale del concime o ammendante (es. solfato ammonico, nitrato di calcio, chelato di ferro, zolfo elementare), la titolazione/formulazione indicativa e la modalità di intervento. Se i parametri sono ottimali, scrivi esplicitamente che non serve concimazione.
                - Allinea rigorosamente il campo "urgenza" allo stato calcolato dal sistema (VERDE -> INFO, GIALLO -> ATTENZIONE, ROSSO -> PERICOLO).
                - Rispetta tassativamente i limiti di lunghezza indicati nello schema JSON.
                """;
    }

    // Costruisce il prompt dinamico ("contents") contenente esclusivamente i valori numerici della misurazione
    // e le soglie ideali delle colture associate alla stazione (Requisito AI-3 di spiegabilità).
    private String costruisciPromptDati(Stazione stazione, Misura misura, List<Coltura> colture,
                                        RisultatoStato risultatoStato, String tipoAnalisi) {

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

    // Costruisce la stringa JSON da salvare nella colonna "parametri_passati" (JSONB) della tabella "suggerimenti".
    // Fotografa i valori esatti dei sensori e delle colture usati per generare questo consiglio (Requisito AI-3).
    private String costruisciJsonParametri(Misura misura, List<Coltura> colture, RisultatoStato risultatoStato) {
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
    // METODI DI SUPPORTO (Isolamento utenti, colture e limiti piano)
    // =====================================================================

    // Restituisce quante analisi manuali al giorno può chiedere l'utente per ogni stazione (Requisito AI-2).
    // Per ora restituisce il valore di default (3).
    // Quando AbbonamentoRepository avrà il metodo findByIdUtenteAndStato(idUtente, "ATTIVO"),
    // basterà aggiungere AbbonamentoRepository e PianoRepository e scommentare:
    //
    // return abbonamentoRepository.findByIdUtenteAndStato(idUtente, "ATTIVO")
    //         .flatMap(abb -> pianoRepository.findById(abb.getIdPiano()))
    //         .map(Piano::getMaxAnalisiAi)
    //         .orElse(MAX_ANALISI_MANUALI_GIORNALIERE);
    public int limiteGiornalieroUtente(Long idUtente) {
        return MAX_ANALISI_MANUALI_GIORNALIERE;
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