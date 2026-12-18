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
@Service
public class EmailService {

    // Indirizzo dell'API di Brevo per mandare UNA email "transazionale" (= scatenata da un'azione dell'utente).
    private static final String BREVO_URL = "https://api.brevo.com/v3/smtp/email";

    private final String apiKey;
    private final String mittenteEmail;
    private final String mittenteNome;
    private final RestClient restClient;

    // @Value legge da application.properties, che a sua volta prende la chiave dal .env.
    public EmailService(@Value("${brevo.api.key:}") String apiKey,
                        @Value("${brevo.mittente.email}") String mittenteEmail,
                        @Value("${brevo.mittente.nome}") String mittenteNome) {
        this.apiKey = apiKey.trim();
        this.mittenteEmail = mittenteEmail;
        this.mittenteNome = mittenteNome;

        // Tempi massimi di attesa, come in GeminiLlmClient: se Brevo non risponde,
        // dopo 10 secondi ci arrendiamo invece di lasciare l'utente ad aspettare per sempre.
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(10));
        factory.setReadTimeout(Duration.ofSeconds(10));
        this.restClient = RestClient.builder().requestFactory(factory).build();
    }

    // Manda un'email di solo testo a UN destinatario.
    // Se qualcosa va storto (chiave mancante o sbagliata, Brevo irraggiungibile) lancia un'eccezione:
    // decide chi chiama cosa dire all'utente.
    public void invia(String destinatario, String oggetto, String testo) {
        if (apiKey.isBlank()) {
            throw new IllegalStateException("BREVO_API_KEY non configurata nel file .env");
        }

        // Il JSON che Brevo si aspetta:
        // { "sender": {"name": "BIOSYNQ", "email": "..."},
        //   "to": [ {"email": "destinatario@..."} ],      ← è una lista: si potrebbe scrivere a più persone
        //   "subject": "...",
        //   "textContent": "..." }
        Map<String, Object> corpo = Map.of(
                "sender", Map.of("name", mittenteNome, "email", mittenteEmail),
                "to", List.of(Map.of("email", destinatario)),
                "subject", oggetto,
                "textContent", testo);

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
