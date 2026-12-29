package com.biosynq.backend.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

import java.time.Duration;
import java.util.List;
import java.util.Map;

// Manda le email del sito (conferma della registrazione e password dimenticata) usando Brevo.
// Non usiamo lo SMTP, che è il modo classico per mandare email, perché Render gratis lo blocca.
// Allora usiamo l'API web di Brevo: è una normale richiesta HTTP POST, come fa GeminiLlmClient con Google.
// Come sono fatte le email (colori, logo, testi, oggetto, mittente) lo decidono i modelli
// che abbiamo creato sul sito di Brevo. Qui diciamo solo quale modello usare e cosa metterci dentro
@Service
public class EmailService {

    // l'indirizzo di Brevo per mandare una email "transazionale", cioè fatta partire da qualcosa che ha fatto l'utente
    private static final String BREVO_URL = "https://api.brevo.com/v3/smtp/email";

    private final String apiKey;
    private final RestClient restClient;

    // Value legge il valore da application.properties, che a sua volta prende la chiave dal file .env.
    // i due punti alla fine (brevo.api.key:) vogliono dire "se non c'è, usa una stringa vuota"
    public EmailService(@Value("${brevo.api.key:}") String apiKey) {
        this.apiKey = apiKey.trim();

        // quanto aspettare al massimo, come in GeminiLlmClient. Se Brevo non risponde
        // dopo 10 secondi lasciamo perdere, sennò l'utente starebbe ad aspettare per sempre
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(10));
        factory.setReadTimeout(Duration.ofSeconds(10));
        this.restClient = RestClient.builder().requestFactory(factory).build();
    }

    // Manda un'email a una persona usando un modello di Brevo.
    // idModello è il numero del modello (quello col # nell'elenco su Brevo),
    // valori sono le cose da mettere al posto di {{ params.nome }}, {{ params.link }} ecc. nel modello.
    // Se qualcosa va storto (chiave che manca o sbagliata, modello non attivo, Brevo che non risponde)
    // lancia un'eccezione, e cosa dire all'utente lo decide chi ha chiamato questo metodo
    public void invia(String destinatario, long idModello, Map<String, Object> valori) {
        if (apiKey.isBlank()) {
            throw new IllegalStateException("BREVO_API_KEY non configurata nel file .env");
        }

        // il JSON che vuole Brevo è fatto così:
        //   { "to": [ {"email": "xxx@xxx.it"} ], "templateId": 1,
        //     "params": { "nome": "Mario", "link": "https://...", "ore": 24 } }
        // "to" è una lista perché volendo si può scrivere a più persone.
        // Map.of e List.of creano al volo una mappa e una lista, e Spring le trasforma in JSON
        Map<String, Object> corpo = Map.of(
                "to", List.of(Map.of("email", destinatario)),
                "templateId", idModello,
                "params", valori);

        // la chiave la mettiamo nell'header "api-key" e non nell'indirizzo, così non finisce mai nei log
        // (abbiamo fatto uguale per Gemini).
        // retrieve() con toBodilessEntity() manda la richiesta e, se la risposta è un errore (4xx o 5xx),
        // lancia un'eccezione. Quello che risponde Brevo (l'id del messaggio) a noi non serve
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
