package com.biosynq.backend.dto;

import com.biosynq.backend.entity.Misura;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;

// Una carta della Home. GET /api/v1/stazioni manda al sito una lista di queste, una per stazione.
// Dentro ci sono pezzi presi da tabelle diverse (stazioni, campi, colture, misure).
// Le cose tecniche o segrete della stazione invece non ci sono (token_hash, mac, intervalli...),
// così non arrivano mai al browser
public record CartaStazioneDto(
        Long idStazione,
        // il nome dato dall'utente, tipo "Oliveto nord"
        String nome,
        // id e nome del campo servono per il filtro per campo.
        // nomeCampo è null se la stazione non è in nessun campo
        Long idCampo,
        String nomeCampo,
        // i nomi delle colture, tipo ["Olivo", "Mandorlo"], usati dal filtro per coltura
        List<String> colture,
        // il colore della carta: VERDE, GIALLO, ROSSO o SCONOSCIUTO, lo calcola StatoService
        String stato,
        // la frase che spiega il colore, tipo "Olivo: umidità del suolo sotto il minimo (12, ideale 15–35)".
        // null se è verde
        String causaStato,
        // se è true la carta diventa grigia con scritto "offline da X ore"
        boolean offline,
        // l'ultima volta che la stazione si è fatta sentire, serve per scrivere
        // "offline da X ore" oppure "aggiornata alle 10:30"
        OffsetDateTime ultimoContatto,
        // i mm di pioggia delle ultime 24 ore. BigDecimal è un numero con la virgola preciso,
        // senza gli arrotondamenti strani che a volte fa il double
        BigDecimal pioggia24hMm,
        // true se nell'ultimo invio il pluviometro ha contato almeno uno scatto
        boolean staPiovendo,
        // la posizione per il pallino sulla mappa. Se la posizione non è ancora stata scelta
        // sono null e la stazione sulla mappa non compare
        Double latitudine,
        Double longitudine,
        // tutti i valori dell'ultima misura (l'entity Misura intera).
        // null se la stazione non ha ancora mandato niente
        Misura ultimaMisura
) {
}
