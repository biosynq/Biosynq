package com.biosynq.backend.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;

// Quello che arriva dal sito quando serve solo l'email dell'utente:
// il bottone "Rimanda l'email" e la pagina "Password dimenticata".
// Il sito manda un JSON { "email": "xxx@xxx.it" } e Spring lo trasforma in questo record,
// che poi va ad AuthController (rimandaConferma e passwordDimenticata)
public record EmailDto(
        // primo controllo: l'email non può essere vuota (come in CodiceDto).
        // se manca, il backend si ferma e risponde con il messaggio scritto qui
        @NotBlank(message = "l'email è obbligatoria")
        // secondo controllo: il testo deve avere la forma di un'email 
        @Email(message = "email non valida")
        // l'unica cosa dentro il record: l'email scritta dall'utente
        String email
) {}
