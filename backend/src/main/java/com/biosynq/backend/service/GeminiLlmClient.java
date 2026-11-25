package com.biosynq.backend.service;

import com.biosynq.backend.dto.RispostaAiDto;
import tools.jackson.databind.JsonNode;     // Rappresenta un nodo generico di un albero JSON (per navigare nella risposta di Gemini).
import tools.jackson.databind.ObjectMapper; // Il convertitore JSON di Spring (Jackson): trasforma testo JSON in oggetti Java e viceversa.
import org.springframework.beans.factory.annotation.Value; // Legge un valore dal file application.properties (o dal .env).
import org.springframework.http.MediaType;          // Costanti per i tipi di contenuto HTTP (es. application/json).
import org.springframework.stereotype.Service;      // Dice a Spring di creare e gestire automaticamente questa classe.
import org.springframework.web.client.RestClient;   // Il client HTTP moderno di Spring Boot per fare chiamate verso server esterni.

import java.util.List;
import java.util.Map;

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
        this.restClient = RestClient.create();
        this.objectMapper = new ObjectMapper();
    }

    // Invia il prompt a Google Gemini e restituisce il consiglio strutturato (urgenza, titolo, testo).
    // Se la chiave manca, la rete cade o Gemini risponde con un errore, lancia un'eccezione:
    // chi chiama questo metodo (il servizio AI) la catturerà per attivare il fallback (Requisito AI-4).
    @Override
    public RispostaAiDto generaConsiglio(String prompt) {

        // 1) Controllo preliminare: se nel file .env non è stata inserita la chiave, non proviamo nemmeno la chiamata.
        if (apiKey.isBlank() || apiKey.equals("INSERISCI_QUI_LA_TUA_CHIAVE_GEMINI")) {
            throw new IllegalStateException("GEMINI_API_KEY non configurata nel file .env");
        }

        // 2) Costruiamo l'URL completo della chiamata POST, es.:
        //    https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash:generateContent?key=AIza...
        String url = GEMINI_BASE_URL + model + ":generateContent?key=" + apiKey;

        // 3) Costruiamo il corpo JSON richiesto dalle API di Gemini.
        //    Usiamo Map.of(...) che Jackson trasforma automaticamente nel JSON:
        //    {
        //      "contents": [ { "parts": [ { "text": "...prompt..." } ] } ],
        //      "generationConfig": { "responseMimeType": "application/json" }
        //    }
        //    "responseMimeType": "application/json" obbliga Gemini a rispondere SOLO con un JSON valido,
        //    senza aggiungere chiacchiere o blocchi ```json intorno!
        Map<String, Object> requestBody = Map.of(
                "contents", List.of(
                        Map.of("parts", List.of(
                                Map.of("text", prompt)
                        ))
                ),
                "generationConfig", Map.of(
                        "responseMimeType", "application/json"
                )
        );

        // 4) Eseguiamo la chiamata HTTP POST verso Google Gemini e riceviamo la risposta grezza come Stringa JSON.
        String rawResponse = restClient.post()
                .uri(url)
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

            if (textNode.isMissingNode() || textNode.asText().isBlank()) {
                throw new IllegalStateException("Risposta di Gemini vuota o in formato inatteso");
            }

            // Il contenuto di "text" è a sua volta la stringa JSON che Gemini ha scritto per noi:
            // {"urgenza": "...", "titolo": "...", "testo": "..."}
            String jsonConsiglio = textNode.asText().trim();

            // Pulizia di sicurezza nel caso il modello aggiungesse comunque i backtick ```json ... ```
            if (jsonConsiglio.startsWith("```")) {
                jsonConsiglio = jsonConsiglio
                        .replaceFirst("^```(?:json)?\\s*", "")
                        .replaceFirst("\\s*```$", "")
                        .trim();
            }

            // Jackson converte la stringa JSON direttamente in un oggetto RispostaAiDto!
            RispostaAiDto dto = objectMapper.readValue(jsonConsiglio, RispostaAiDto.class);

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
