package com.biosynq.backend.service;

import com.biosynq.backend.dto.RispostaAiDto;

// Interfaccia per disaccoppiare il resto del backend dal fornitore di intelligenza artificiale (Requisito RNF-7).
// Il servizio dei suggerimenti chiamerà sempre e solo questo metodo "generaConsiglio(systemInstruction, promptDati)",
// senza sapere se dietro c'è Google Gemini, OpenAI (ChatGPT) o un altro modello.
// Se in futuro si vorrà cambiare modello AI, basterà creare una nuova classe che implementa LlmClient
// senza dover modificare una sola riga del resto dell'applicazione.
public interface LlmClient {

    // Riceve separatamente:
    // - systemInstruction: le regole fisse di ruolo, stile tecnico, lunghezza e formato;
    // - promptDati: i dati numerici variabili dei sensori e le soglie delle colture della stazione;
    // e restituisce il consiglio strutturato (urgenza, titolo, testo).
    RispostaAiDto generaConsiglio(String systemInstruction, String promptDati);
}
