package com.biosynq.backend.dto;

// Serve per il contatore vicino al bottone "Misura ora", quello che scrive "4 su 5 rimaste oggi".
// Il backend lo manda al sito come JSON { "rimaste": 4, "limite": 5 }
// (lo riempie StazioneWebService.contaLettureForzate)
public record LettureForzateDto(
        // quante letture immediate si possono ancora chiedere oggi.
        // non va mai sotto zero, ci pensa Math.max nel service
        int rimaste,
        // quante se ne possono chiedere in tutto in un giorno: dipende dal piano
        // dell'utente (colonna max_letture_forzate della tabella dei piani)
        int limite
) {}
