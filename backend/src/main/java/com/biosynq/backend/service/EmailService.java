package com.biosynq.backend.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

import java.time.Duration;
import java.util.List;
import java.util.Map;

// Manda le email del sito (conferma della registrazione, password dimenticata) tramite Brevo.
// Non usiamo lo SMTP (il "modo classico" di mandare email): Render gratuito lo blocca.
// Usiamo invece l'API web di Brevo: una normale richiesta HTTP POST, come fa GeminiLlmClient con Google.
// L'aspetto delle email (colori, logo, testi, oggetto e mittente) sta nei MODELLI creati sul sito di Brevo:
// qui diciamo solo quale modello usare e con quali valori riempirlo.
@Service
public class EmailService {

    // Indirizzo dell'API di Brevo per mandare UNA email "transazionale" (= scatenata da un'azione dell'utente).
    private static final String BREVO_URL = "https://api.brevo.com/v3/smtp/email";

    private final String apiKey;
    private final RestClient restClient;

    // @Value legge da application.properties, che a sua volta prende la chiave dal .env.
    public EmailService(@Value("${brevo.api.key:}") String apiKey) {
        this.apiKey = apiKey.trim();

        // Tempi massimi di attesa, come in GeminiLlmClient: se Brevo non risponde,
        // dopo 10 secondi ci arrendiamo invece di lasciare l'utente ad aspettare per sempre.
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(10));
        factory.setReadTimeout(Duration.ofSeconds(10));
        this.restClient = RestClient.builder().requestFactory(factory).build();
    }

    // Manda un'email a UN destinatario usando un modello di Brevo.
    // idModello = il numero del modello (il # nell'elenco di Brevo);
    // valori    = cosa mettere al posto di {{ params.nome }}, {{ params.link }}... dentro il modello.
    // Se qualcosa va storto (chiave mancante o sbagliata, modello non attivo, Brevo irraggiungibile)
    // lancia un'eccezione: decide chi chiama cosa dire all'utente.
    public void invia(String destinatario, long idModello, Map<String, Object> valori) {
        if (apiKey.isBlank()) {
            throw new IllegalStateException("BREVO_API_KEY non configurata nel file .env");
        }

        // Il JSON che Brevo si aspetta:
        // { "to": [ {"email": "destinatario@..."} ],      ← è una lista: si potrebbe scrivere a più persone
        //   "templateId": 1,
        //   "params": { "nome": "Mario", "link": "https://...", "ore": 24 } }
        Map<String, Object> corpo = Map.of(
                "to", List.of(Map.of("email", destinatario)),
                "templateId", idModello,
                "params", valori);

        // La chiave va nell'header "api-key" (non nell'indirizzo: così non finisce mai nei log, stessa scelta fatta per Gemini).
        // retrieve() + toBodilessEntity() = "manda, e se la risposta è un errore (4xx o 5xx) lancia un'eccezione";
        // il contenuto della risposta (l'id del messaggio) non ci serve.
        restClient.post()
                .uri(BREVO_URL)
                .header("api-key", apiKey)
                .contentType(MediaType.APPLICATION_JSON)
                .accept(MediaType.APPLICATION_JSON)
                .body(corpo)
                .retrieve()
                .toBodilessEntity();
    }
}
