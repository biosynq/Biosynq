package com.biosynq.backend.dto;

// Il contatore delle richieste manuali all'AI (requisito FE-6), per il sito:
// es. { "rimaste": 2, "limite": 3 } → "Ti restano 2 richieste su 3 oggi".
public record RichiesteAiDto(
        int rimaste,   // quante richieste manuali si possono ancora fare oggi (mai sotto 0)
        int limite     // quante se ne possono fare in un giorno (oggi 3, poi dipenderà dal piano)
) {
}
