package com.biosynq.backend.dto;

import com.biosynq.backend.entity.Coltura;

// Una sola coltura della stazione, come si vede nella pagina della stazione:
// le sue soglie e il colore che le viene dall'ultima misura.
// Ci serve per far vedere lo stato coltura per coltura e per disegnare i tachimetri,
// che hanno bisogno del minimo e del massimo.
// La Coltura la mandiamo tutta intera, tanto dentro ci sono solo il nome e le soglie
// e non c'è niente di privato
public record StatoColturaDto(
        // la coltura con nome e soglie (umidSuoloMin, umidSuoloMax ecc.)
        Coltura coltura,
        // il colore solo di questa coltura: VERDE, GIALLO, ROSSO oppure SCONOSCIUTO
        String stato,
        // la frase che spiega il colore, tipo "Vite: umidità del suolo sotto il minimo".
        // se la coltura è verde non c'è niente da spiegare e resta null
        String causa
) {
}
