package com.biosynq.backend.dto;

import com.biosynq.backend.entity.Piano;
import com.biosynq.backend.entity.Utente;

import java.time.OffsetDateTime;

// Il JSON che mandiamo al browser quando parliamo di un utente (registrazione, login, profilo).
// È il "filtro" dell'entity Utente: passwordHash e ruolo NON ci sono, quindi non escono mai.
public record ProfiloDto(
        Long idUtente,
        String nomeUtente,
        String email,
        String chiaveUtenteStazioni,   // da mostrare in "Impostazioni profilo" (tasto Copia)
        OffsetDateTime dataCreazione,
        // Il piano dell'abbonamento ATTIVO (Free o Pro) con i suoi limiti: il sito lo usa per
        // mostrarlo nel Profilo e per spegnere ciò che il piano non permette (es. grafico a 30 giorni).
        // La riga del piano non ha niente di segreto, quindi la mandiamo così com'è.
        // null = l'utente non ha un abbonamento attivo (non dovrebbe succedere).
        Piano piano
) {

    // Trasforma l'entity (riga del database) nel DTO (JSON per il browser).
    // "static" = si chiama sulla classe, senza creare prima un oggetto: ProfiloDto.da(utente, piano).
    public static ProfiloDto da(Utente utente, Piano piano) {
        return new ProfiloDto(
                utente.getIdUtente(),
                utente.getNomeUtente(),
                utente.getEmail(),
                utente.getChiaveUtenteStazioni(),
                utente.getDataCreazione(),
                piano
        );
    }
}
