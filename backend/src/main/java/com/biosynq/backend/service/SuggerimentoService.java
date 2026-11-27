package com.biosynq.backend.service;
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
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.ObjectMapper;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

// Il "cervello" dell'AI(tabella "suggerimenti"). Decide quando chiamare l'LLM(Requisito AI-1: solo se critico + cooldown; Requisito AI-2: limite giornaliero manuale).
// costruisce il prompt da inviare a Gemini(RF AI-3), gestisce il fallback sull'ultimo consiglio salvato se Gemini non risponde (Requisito AI-4).
@Service
public class SuggerimentoService {
    
    //IL fuso orario italiano: serve per calcolare correttamente la mezzanotte di oggi, che è il limite per il conteggio delle analisi manuali giornaliere.
    private static final ZoneId ROMA = ZoneId.of("Europe/Rome");

    // tempo minimo di cooldown tra due analisi automatiche consecutive (Requisito AI-1)
    // per evitare di interrogare l'LLM a ogni pacchetto dati quando l'anomalia persiste.
    private static final int ORE_COOLDOWN_AUTOMATICA = 6;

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
        // Durante le 6 ore di cooldown blocchiamo l'esecuzione per consumare meno chiamate all'AI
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

    // Costruisce il prompt, interroga l'LLM tramite LlmClient, salva il Suggerimento nel DB
    // e applica il Fallback (Requisito AI-4) se il servizio AI non è raggiungibile o i token sono esauriti.
    private Suggerimento eseguiAnalisiAi(Stazione stazione, Misura misura, List<Coltura> colture, String tipoAnalisi) {

        RisultatoStato risultatoStato = statoService.statoStazione(misura, colture);
        String jsonParametri = costruisciJsonParametri(misura, colture, risultatoStato);
        String prompt = costruisciPrompt(stazione, misura, colture, risultatoStato, tipoAnalisi);

        try {
            // 1) Tenta la chiamata all'LLM (Google Gemini tramite l'interfaccia LlmClient - RNF-7).
            RispostaAiDto rispostaAi = llmClient.generaConsiglio(prompt);

            // 2) Se la chiamata ha successo, crea e salva il nuovo Suggerimento nella tabella "suggerimenti".
            Suggerimento nuovo = new Suggerimento();
            nuovo.setIdStazione(stazione.getIdStazione());
            nuovo.setTipoAnalisi(tipoAnalisi);
            nuovo.setUrgenza(rispostaAi.getUrgenza());
            nuovo.setTitolo(rispostaAi.getTitolo());
            nuovo.setTesto(rispostaAi.getTesto());
            nuovo.setParametriPassati(jsonParametri);
            nuovo.setLetta(false);

            return suggerimentoRepository.save(nuovo);

        } catch (Exception e) {
            // 3) FALLBACK (Requisito AI-4): se Gemini non risponde (es. 503 sovraccarico, timeout, token esauriti),
            //    non facciamo crashare l'applicazione ma restituiamo l'ultimo consiglio salvato per questa stazione.
            return suggerimentoRepository
                    .findFirstByIdStazioneOrderByDataCreazioneDesc(stazione.getIdStazione())
                    .orElseGet(() -> creaSuggerimentoFallbackDefault(stazione, risultatoStato, tipoAnalisi, jsonParametri));
        }
    }

    // Costruisce il prompt testuale per l'LLM esplicitando tutti i valori numerici e le soglie (Requisito AI-3).
    private String costruisciPrompt(Stazione stazione, Misura misura, List<Coltura> colture,
                                    RisultatoStato risultatoStato, String tipoAnalisi) {

        StringBuilder sb = new StringBuilder();
        sb.append("Sei un agronomo esperto del sistema Biosynq. ");
        sb.append("Stai eseguendo un'analisi ").append(tipoAnalisi).append(" per la stazione '")
          .append(stazione.getNome() != null ? stazione.getNome() : "ID " + stazione.getIdStazione()).append("'. ");
        sb.append("Stato attuale calcolato dal sistema: ").append(risultatoStato.stato());
        if (risultatoStato.causa() != null) {
            sb.append(" (Motivo: ").append(risultatoStato.causa()).append(")");
        }
        sb.append(".\n\n");

        // Dati rilevati dai sensori
        sb.append("VALORI ATTUALI DEI SENSORI:\n");
        sb.append("- Temperatura aria: ").append(misura.getTemperaturaAria()).append(" °C\n");
        sb.append("- Umidità aria: ").append(misura.getUmiditaAria()).append(" %\n");
        sb.append("- Temperatura suolo: ").append(misura.getTemperaturaSuolo()).append(" °C\n");
        sb.append("- Umidità suolo: ").append(misura.getUmiditaSuolo()).append(" %\n");
        sb.append("- pH suolo: ").append(misura.getPhSuolo()).append("\n");
        sb.append("- Conducibilità elettrica (EC) suolo: ").append(misura.getEcSuolo()).append(" µS/cm\n");
        sb.append("- Nutrienti NPK (ATTENZIONE: valori puramente indicativi stimati dalla sonda): ")
          .append("Azoto=").append(misura.getAzoto()).append(" mg/kg, ")
          .append("Fosforo=").append(misura.getFosforo()).append(" mg/kg, ")
          .append("Potassio=").append(misura.getPotassio()).append(" mg/kg\n\n");

        // Colture associate alla stazione e relative soglie ideali
        if (colture.isEmpty()) {
            sb.append("COLTURE ASSOCIATE: nessuna coltura specificata.\n\n");
        } else {
            sb.append("COLTURE ASSOCIATE E SOGLIE IDEALI:\n");
            for (Coltura c : colture) {
                sb.append("- ").append(c.getNomeColtura())
                  .append(": umidità suolo ideale ").append(c.getUmidSuoloMin()).append("-").append(c.getUmidSuoloMax()).append("%, ")
                  .append("pH ideale ").append(c.getPhMin()).append("-").append(c.getPhMax()).append(", ")
                  .append("temperatura aria ideale ").append(c.getTempAriaMin()).append("-").append(c.getTempAriaMax()).append(" °C, ")
                  .append("soglia rischio gelo suolo <= ").append(c.getTempGelo()).append(" °C.\n");
            }
            sb.append("\n");
        }

        // Istruzioni sul formato JSON e sulla spiegabilità (Requisito AI-3)
        sb.append("Fornisci un consiglio agronomico pratico in italiano citando esplicitamente nel testo i valori numerici rilevati e le soglie superate. ");
        sb.append("Rispondi SOLO con un oggetto JSON valido con esattamente queste 3 chiavi: ")
          .append("\"urgenza\" (scegli tra INFO, ATTENZIONE, PERICOLO), ")
          .append("\"titolo\" (titolo breve e chiaro in italiano), ")
          .append("\"testo\" (spiegazione e azioni consigliate citando i numeri esatti dei sensori).");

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
    private int limiteGiornalieroUtente(Long idUtente) {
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