package com.biosynq.backend.dto;

// Il contatore accanto a "Misura ora": { "rimaste": 4, "limite": 5 } → "4 su 5 rimaste oggi".
public record LettureForzateDto(
        int rimaste,   // quante letture immediate si possono ancora chiedere oggi (mai sotto 0)
        int limite     // quante se ne possono chiedere in un giorno (max_letture_forzate del piano)
) {}
