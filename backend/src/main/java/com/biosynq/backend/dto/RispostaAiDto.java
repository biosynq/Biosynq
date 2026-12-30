package com.biosynq.backend.dto;

import lombok.AllArgsConstructor;   // Genera un costruttore con tutti i campi (comodo per creare l'oggetto al volo).
import lombok.Data;                 // Genera automaticamente getter, setter, toString(), equals() e hashCode().
import lombok.NoArgsConstructor;    // Genera il costruttore vuoto (obbligatorio per Jackson quando legge il JSON).

// Il "modulo" (DTO) che rappresenta la risposta strutturata generata dall'AI (Gemini).
// Chiediamo a Gemini di risponderci con un JSON che ha esattamente queste tre chiavi
// (urgenza, titolo, testo), che poi copieremo dentro l'entità Suggerimento da salvare nel DB.
@Data
@NoArgsConstructor
@AllArgsConstructor
public class RispostaAiDto {

    // Il livello di gravità scelto dall'AI: deve essere "INFO", "ATTENZIONE" o "PERICOLO"
    // (corrisponde alla colonna "urgenza" della tabella "suggerimenti").
    private String urgenza;

    // Un titolo breve e chiaro del problema o consiglio (es. "Carenza idrica sull'Olivo").
    private String titolo;

    // La spiegazione completa dell'agronomo virtuale con le azioni consigliate
    // e i valori numerici dei sensori su cui si basa (requisito AI-3 di spiegabilità).
    private String testo;
}
