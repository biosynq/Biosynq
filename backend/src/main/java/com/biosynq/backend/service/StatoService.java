package com.biosynq.backend.service;

import com.biosynq.backend.entity.Coltura;
import com.biosynq.backend.entity.Misura;
import org.springframework.stereotype.Service;

import java.util.List;

// Calcola lo stato (VERDE / GIALLO / ROSSO) di una stazione confrontando le misure
// con le soglie delle sue colture. È la stessa regola di frontend/src/logica/soglie.js,
// ma qui è quella ufficiale: il colore lo decide il backend (uguale per sito e AI).
@Service
public class StatoService {

    // Stato di UNA misura per UNA coltura = il parametro peggiore.
    // L'NPK non conta (è solo stimato dalla sonda). Il gelo si aggiungerà nel prossimo passo.
    public String statoColtura(Misura misura, Coltura coltura) {

        // Lo stato di ogni parametro, confrontato con le soglie di questa coltura
        List<String> stati = List.of(
                statoParametro(misura.getUmiditaSuolo(), coltura.getUmidSuoloMin(), coltura.getUmidSuoloMax()),
                statoParametro(misura.getPhSuolo(), coltura.getPhMin(), coltura.getPhMax()),
                statoParametro(misura.getTemperaturaAria(), coltura.getTempAriaMin(), coltura.getTempAriaMax())
        );

        // Dal peggiore al migliore: il primo che trovo è la risposta.
        // SCONOSCIUTO non conta (deciso il 21/11): arriva in fondo solo se TUTTI i sensori sono guasti.
        if (stati.contains("ROSSO")) return "ROSSO";
        if (stati.contains("GIALLO")) return "GIALLO";
        if (stati.contains("VERDE")) return "VERDE";
        return "SCONOSCIUTO";
    }

    // Stato di UN parametro rispetto al suo range ideale [min, max].
    // Dentro il range = VERDE; fuori fino a 1/4 dell'ampiezza del range = GIALLO; oltre = ROSSO.
    // Esempio: umidità ideale 15–35 → ampiezza 20 → giallo fino a 5 punti fuori (10–15 o 35–40).
    private String statoParametro(Double valore, double min, double max) {

        // Sensore guasto: la stazione ha mandato null. Non sappiamo il valore,
        // quindi non possiamo dire che va bene né che va male.
        if (valore == null) {
            return "SCONOSCIUTO";
        }

        if (valore >= min && valore <= max) {
            return "VERDE";
        }

        // Quanto è fuori: distanza dal limite superato (sotto il min o sopra il max)
        double distanza = valore < min ? min - valore : valore - max;
        double ampiezza = max - min;

        if (distanza <= ampiezza / 4) {
            return "GIALLO";
        }
        return "ROSSO";
    }
}
