package com.biosynq.backend.dto;

import com.biosynq.backend.entity.Utente;

import java.time.OffsetDateTime;

// Il JSON che mandiamo al browser quando parliamo di un utente (registrazione, login, profilo).
// È il "filtro" dell'entity Utente: passwordHash e ruolo NON ci sono, quindi non escono mai.
public record ProfiloDto(
        Long idUtente,
        String nomeUtente,
        String email,
        String chiaveUtenteStazioni,   // da mostrare in "Impostazioni profilo" (tasto Copia)
        OffsetDateTime dataCreazione
) {

    // Trasforma l'entity (riga del database) nel DTO (JSON per il browser).
    // "static" = si chiama sulla classe, senza creare prima un oggetto: ProfiloDto.da(utente).
    public static ProfiloDto da(Utente utente) {
        return new ProfiloDto(
                utente.getIdUtente(),
                utente.getNomeUtente(),
                utente.getEmail(),
                utente.getChiaveUtenteStazioni(),
                utente.getDataCreazione()
        );
    }
}
