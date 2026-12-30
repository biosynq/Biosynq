package com.biosynq.backend.dto;

// Il contatore delle richieste manuali all'AI (requisito FE-6), quelle che l'utente fa
// col bottone dei consigli. Il sito lo usa per scrivere "Ti restano 2 richieste su 3 oggi".
// Il backend lo manda come JSON { "rimaste": 2, "limite": 3 } (lo riempie StazioneWebService.richiesteAi)
public record RichiesteAiDto(
        // quante richieste si possono ancora fare oggi, mai sotto zero (c'è Math.max nel service)
        int rimaste,
        // il massimo di richieste in un giorno, dipende dal piano dell'utente
        int limite
) {
}
