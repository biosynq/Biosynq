package com.biosynq.backend.dto;

import com.biosynq.backend.entity.Piano;
import com.biosynq.backend.entity.Utente;

import java.time.OffsetDateTime;

// Quello che mandiamo al browser quando c'è di mezzo un utente (registrazione, login, profilo).
// Fa da filtro sull'entity Utente: passwordHash e ruolo qui non ci sono, quindi non escono mai dal backend
public record ProfiloDto(
        Long idUtente,
        String nomeUtente,
        String email,
        // la chiave da mettere nelle stazioni, si vede nelle impostazioni del profilo (col tasto Copia)
        String chiaveUtenteStazioni,
        OffsetDateTime dataCreazione,
        // il piano dell'abbonamento attivo (Free o Pro) con i suoi limiti.
        // il sito lo fa vedere nel profilo e lo usa per spegnere le cose che il piano non permette,
        // tipo il grafico a 30 giorni. La riga del piano non ha niente di segreto quindi la mandiamo intera.
        // null se l'utente non ha un abbonamento attivo, ma non dovrebbe mai succedere
        Piano piano
) {

    // Prende l'entity (la riga del database) e la trasforma nel DTO da mandare al browser.
    // static vuol dire che si chiama direttamente sulla classe, senza creare prima un oggetto:
    // si scrive ProfiloDto.da(utente, piano)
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
