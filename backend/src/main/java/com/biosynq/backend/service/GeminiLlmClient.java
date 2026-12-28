package com.biosynq.backend.service;

import java.time.Duration;                          // Rappresenta una durata di tempo (es. 10 secondi), usata per i timeout.
import java.util.LinkedHashMap;                     // Mappa che mantiene l'ordine di inserimento delle chiavi nel JSON.
import java.util.List;                              // Lista ordinata di elementi, usata per costruire gli array JSON.
import java.util.Map;                               // Coppie chiave-valore, usate per costruire gli oggetti JSON della richiesta.

import org.springframework.beans.factory.annotation.Value; // Legge un valore dal file application.properties (o dal .env).
import org.springframework.http.MediaType;                 // Costanti per i tipi di contenuto HTTP (es. application/json).
import org.springframework.http.client.SimpleClientHttpRequestFactory; // Permette di impostare i tempi massimi di attesa (timeout) del RestClient.
import org.springframework.stereotype.Service;             // Dice a Spring di creare e gestire automaticamente questa classe.
import org.springframework.web.client.RestClient;          // Il client HTTP moderno di Spring Boot per fare chiamate verso server esterni.

import com.biosynq.backend.dto.RispostaAiDto;              // Il DTO (urgenza, titolo, testo) restituito al servizio dei suggerimenti.

import tools.jackson.databind.JsonNode;                    // Rappresenta un nodo generico di un albero JSON (per navigare nella risposta di Gemini).
import tools.jackson.databind.ObjectMapper;                // Il convertitore JSON di Spring (Jackson): trasforma testo JSON in oggetti Java e viceversa.

// Implementazione concreta di LlmClient che parla con le API di Google Gemini (Requisito RNF-7).
// Quando qualcuno nel backend chiede un "LlmClient", Spring gli passa automaticamente questa classe.
@Service
public class GeminiLlmClient implements LlmClient {

    // Indirizzo base delle API ufficiali di Google Gemini.
    private static final String GEMINI_BASE_URL = "https://generativelanguage.googleapis.com/v1beta/models/";

    // La chiave segreta letta da application.properties -> gemini.api.key (che a sua volta la prende da .env).
    private final String apiKey;

    // Il nome del modello scelto in application.properties (es. "gemini-2.5-flash").
    private final String model;

    // Il client HTTP per inviare le richieste POST ai server di Google.
    private final RestClient restClient;

    // Il traduttore JSON (Jackson) per leggere la risposta di Gemini e convertirla in RispostaAiDto.
    private final ObjectMapper objectMapper;

    // Costruttore: all'avvio Spring inietta i valori di application.properties tramite @Value.
    public GeminiLlmClient(
            @Value("${gemini.api.key:}") String apiKey,
            @Value("${gemini.model:gemini-3.5-flash-lite}") String model) {
        this.apiKey = apiKey != null ? apiKey.trim() : "";
        this.model = model != null ? model.trim() : "gemini-3.5-flash-lite";
        // CORREZIONE (Francesco, 25/11) - TEMPI MASSIMI DI ATTESA (timeout).
        // Prima c'era "RestClient.create()", che NON ha nessun tempo massimo: se i server di Google
        // ricevono la richiesta ma non rispondono (succede quando sono sovraccarichi), il backend
        // resterebbe fermo ad aspettare per sempre. Il problema è che i metodi @Scheduled di Spring
        // (il controllo periodico dell'AI) di default girano tutti su UN SOLO "operaio" (thread):
        // se quell'operaio resta bloccato qui, si fermano anche tutti gli altri timer del backend,
        // senza nessun errore visibile nei log. Con i timeout, invece, dopo il tempo stabilito
        // la chiamata lancia un'eccezione, e il servizio AI può fare il fallback (Requisito AI-4):
        // salta l'analisi e riprova al giro successivo.
        //  - connectTimeout = quanto aspettare per COLLEGARSI ai server di Google (10 secondi bastano:
        //    se in 10 secondi non riesce nemmeno a collegarsi, la rete o Google hanno un problema);
        //  - readTimeout = quanto aspettare la RISPOSTA una volta collegati (60 secondi: Gemini deve
        //    "pensare" e scrivere il testo, di solito ci mette pochi secondi, 60 è un margine ampio).
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(10));
        factory.setReadTimeout(Duration.ofSeconds(60));
        this.restClient = RestClient.builder()
                .requestFactory(factory)
                .build();

        this.objectMapper = new ObjectMapper();
    }

    // Invia a Google Gemini le istruzioni di sistema (ruolo e stile) e i dati della misurazione,
    // restituendo il consiglio strutturato (urgenza, titolo, testo) vincolato tramite responseSchema.
    // Se la chiave manca, la rete cade o Gemini risponde con un errore, lancia un'eccezione:
    // chi chiama questo metodo (il servizio AI) la catturerà per attivare il fallback (Requisito AI-4).
    @Override
    public RispostaAiDto generaConsiglio(String systemInstruction, String promptDati) {

        // 1) Controllo preliminare: se nel file .env non è stata inserita la chiave, non proviamo nemmeno la chiamata.
        if (apiKey.isBlank() || apiKey.equals("INSERISCI_QUI_LA_TUA_CHIAVE_GEMINI")) {
            throw new IllegalStateException("GEMINI_API_KEY non configurata nel file .env");
        }

        // 2) Costruiamo l'URL completo della chiamata POST, es.:
        //    https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash:generateContent
        //
        // CORREZIONE (Francesco, 25/11) - LA CHIAVE NON STA PIÙ NELL'INDIRIZZO.
        // Prima l'indirizzo finiva con "?key=AIza...", cioè la chiave segreta era scritta dentro l'URL.
        // Il problema: quando la connessione cade, Spring scrive nei log un errore del tipo
        //   I/O error on POST request for "https://...:generateContent?key=AIza...": ...
        // cioè stampa l'indirizzo COMPLETO, chiave compresa. Quei log si vedono nel terminale e,
        // una volta online, nel pannello di Render: chiunque li legga (o a cui li giriamo per chiedere
        // aiuto) potrebbe copiarsi la chiave e consumare il nostro limite gratuito (errore 429 per noi).
        // Avevamo deciso "mai chiavi o token nei log". Google accetta la chiave anche in un HEADER
        // (un campo "nascosto" della richiesta, che Spring non stampa negli errori): vedi il punto 4.
        String url = GEMINI_BASE_URL + model + ":generateContent";

        // 3) Costruiamo lo schema JSON rigido ("responseSchema") che obbliga il motore di Gemini a:
        //    - restituire SEMPRE e SOLO le 3 chiavi obbligatorie ("urgenza", "titolo", "testo");
        //    - limitare "urgenza" ai 3 valori ammessi dal database ("INFO", "ATTENZIONE", "PERICOLO");
        //    - rispettare i limiti di parole e la struttura in 3 frasi tecniche nelle description.
        Map<String, Object> propertiesSchema = new LinkedHashMap<>();
        propertiesSchema.put("urgenza", Map.of(
                "type", "STRING",
                "enum", List.of("INFO", "ATTENZIONE", "PERICOLO")
        ));
        propertiesSchema.put("titolo", Map.of(
                "type", "STRING",
                "description", "Titolo tecnico sintetico dell'esito agronomico (massimo 8 parole)."
        ));
        propertiesSchema.put("testo", Map.of(
                "type", "STRING",
                // 28/12: la parte (1) è brevissima e senza numeri (l'utente li vede già), la (3) è la più importante
                "description", "Consiglio operativo in 3 parti (totale 60-90 parole): (1) BREVISSIMA, una sola frase di massimo 12 parole che nomina il problema principale, senza ripetere i valori; (2) MEDIA, una o due frasi sull'effetto dei parametri rilevanti in questo momento (umidità e temperatura del suolo e dell'aria, pH, EC, pioggia recente) sull'assorbimento dei nutrienti e sullo stato della pianta, ignorando quelli nella norma (ricordando che i valori NPK della sonda sono solo stimati); (3) LA PARTE PIÙ IMPORTANTE E PIÙ LUNGA: le azioni concrete da fare su irrigazione, concimazione, protezione di foglie e frutti e lavori in campo, con quando farle ed eventuale concime/ammendante specifico con formulazione indicativa (solo se realmente necessario e MAI basandosi solo sull'NPK; se i parametri sono ottimali indicare che non serve concimazione)."
        ));

        Map<String, Object> responseSchema = Map.of(
                "type", "OBJECT",
                "properties", propertiesSchema,
                "required", List.of("urgenza", "titolo", "testo")
        );

        // Configurazione della generazione:
        // - temperature: 0.15 -> riduce la creatività casuale garantendo risposte tecniche, uniformi e ripetibili;
        // - responseMimeType: "application/json" -> vieta testo extra o blocchi Markdown ```json;
        // - responseSchema -> applica i vincoli strutturali e di lunghezza definiti sopra.
        Map<String, Object> generationConfig = Map.of(
                "temperature", 0.15,
                "responseMimeType", "application/json",
                "responseSchema", responseSchema
        );

        // Corpo completo della richiesta a Gemini, separando:
        // - "system_instruction": regole fisse di ruolo, stile e chimica agraria;
        // - "contents": i soli dati numerici della stazione e delle colture;
        // - "generationConfig": i vincoli tecnici e lo schema JSON.
        Map<String, Object> requestBody = new LinkedHashMap<>();
        if (systemInstruction != null && !systemInstruction.isBlank()) {
            requestBody.put("system_instruction", Map.of(
                    "parts", List.of(Map.of("text", systemInstruction))
            ));
        }
        requestBody.put("contents", List.of(
                Map.of("parts", List.of(Map.of("text", promptDati)))
        ));
        requestBody.put("generationConfig", generationConfig);

        // 4) Eseguiamo la chiamata HTTP POST verso Google Gemini e riceviamo la risposta grezza come Stringa JSON.
        //    La chiave viaggia nell'header "x-goog-api-key" (nome stabilito da Google), non nell'URL:
        //    vedi la correzione al punto 2.
        String rawResponse = restClient.post()
                .uri(url)
                .header("x-goog-api-key", apiKey)
                .contentType(MediaType.APPLICATION_JSON)
                .body(requestBody)
                .retrieve()
                .body(String.class);

        // 5) Estraiamo il testo JSON generato da Gemini e lo trasformiamo nel nostro RispostaAiDto.
        return estraiRispostaDaJsonGemini(rawResponse);
    }

    // Metodo privato di supporto: naviga nella scatola JSON di Google Gemini
    // (candidates[0] -> content -> parts[0] -> text) e converte quel testo in RispostaAiDto.
    private RispostaAiDto estraiRispostaDaJsonGemini(String rawResponse) {
        try {
            // Legge l'intero JSON restituito da Google come un albero di nodi.
            JsonNode root = objectMapper.readTree(rawResponse);

            // Scende lungo il percorso: candidates -> primo elemento [0] -> content -> parts -> primo elemento [0] -> text
            JsonNode textNode = root
                    .path("candidates")
                    .path(0)
                    .path("content")
                    .path("parts")
                    .path(0)
                    .path("text");

            // Nota (Francesco, 25/11): in Jackson 3 (quello di Spring Boot 4) il metodo per leggere il testo
            // di un nodo si chiama asString(); il vecchio asText() esiste ancora ma è il nome di Jackson 2,
            // tenuto solo per compatibilità. Fanno la stessa cosa.
            if (textNode.isMissingNode() || textNode.asString().isBlank()) {
                throw new IllegalStateException("Risposta di Gemini vuota o in formato inatteso");
            }

            // Il contenuto di "text" è a sua volta la stringa JSON che Gemini ha scritto per noi:
            // {"urgenza": "...", "titolo": "...", "testo": "..."}
            String jsonConsiglio = textNode.asString().trim();

            // Pulizia di sicurezza nel caso il modello aggiungesse comunque i backtick ```json ... ```
            if (jsonConsiglio.startsWith("```")) {
                jsonConsiglio = jsonConsiglio
                        .replaceFirst("^```(?:json)?\\s*", "")
                        .replaceFirst("\\s*```$", "")
                        .trim();
            }

            // Jackson converte la stringa JSON direttamente in un oggetto RispostaAiDto!
            RispostaAiDto dto = objectMapper.readValue(jsonConsiglio, RispostaAiDto.class);

            // CORREZIONE (Francesco, 25/11) - CONTROLLO DI TITOLO E TESTO.
            // Gli LLM ogni tanto rispondono con un JSON incompleto, ad esempio senza "titolo":
            //   {"urgenza": "INFO", "testo": "..."}
            // In quel caso Jackson lascia dto.getTitolo() = null. Senza questo controllo l'errore
            // salterebbe fuori solo DOPO, al momento di salvare il Suggerimento: nella tabella
            // "suggerimenti" le colonne titolo e testo sono obbligatorie (NOT NULL / nullable = false),
            // quindi il database rifiuterebbe la riga con un errore lungo e poco chiaro, che non fa
            // capire che la colpa è della risposta di Gemini. Controllando qui, l'errore ha un messaggio
            // chiaro e arriva subito al servizio AI, che fa il fallback (Requisito AI-4).
            // isBlank() scarta anche le stringhe vuote "" o fatte solo di spazi "   ".
            if (dto.getTitolo() == null || dto.getTitolo().isBlank()
                    || dto.getTesto() == null || dto.getTesto().isBlank()) {
                throw new IllegalStateException("Gemini ha risposto senza titolo o senza testo");
            }

            // Normalizziamo l'urgenza per essere sicuri al 100% che rispetti il CHECK del database
            // ('INFO', 'ATTENZIONE', 'PERICOLO').
            dto.setUrgenza(normalizzaUrgenza(dto.getUrgenza()));

            return dto;

        } catch (Exception e) {
            // Qualsiasi errore di parsing viene rilanciato: penserà il servizio AI a usare il fallback (AI-4).
            throw new RuntimeException("Errore nella lettura della risposta di Gemini: " + e.getMessage(), e);
        }
    }

    // Garantisce che il campo "urgenza" abbia sempre uno dei tre valori ammessi dalla tabella "suggerimenti".
    private String normalizzaUrgenza(String urgenza) {
        if (urgenza == null) {
            return "INFO";
        }
        String pulita = urgenza.trim().toUpperCase();
        return switch (pulita) {
            case "INFO", "ATTENZIONE", "PERICOLO" -> pulita;
            default -> "ATTENZIONE";
        };
    }
}
