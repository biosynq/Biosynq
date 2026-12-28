package com.biosynq.backend.service;

import com.biosynq.backend.entity.Coltura;
import com.biosynq.backend.entity.Misura;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

// Calcola lo stato (VERDE / GIALLO / ROSSO / SCONOSCIUTO) di una stazione confrontando
// l'ultima misura con le soglie delle sue colture, e la frase che spiega il perché (causa_stato).
// È la regola ufficiale: il colore lo decide il backend (uguale per sito e AI).
//
// Uso (StazioneService, dopo aver salvato una misura):
//   RisultatoStato r = statoService.statoStazione(misura, colture);
//   stazione.setStato(r.stato());
//   stazione.setCausaStato(r.causa());
@Service
public class StatoService {

    // Il risultato di un controllo: il colore + la frase che lo spiega (null se è tutto a posto).
    // "record" = classe che contiene solo dati: Java scrive da solo costruttore e getter
    // (si leggono con r.stato() e r.causa(), senza "get").
    public record RisultatoStato(String stato, String causa) {}

    // ---------------------------------------------------------------
    // 1) LIVELLO STAZIONE: il colore peggiore tra tutte le sue colture
    // ---------------------------------------------------------------
    public RisultatoStato statoStazione(Misura misura, List<Coltura> colture) {

        // Stazione ancora senza colture (es. appena abbinata): non c'è niente con cui confrontare.
        if (colture.isEmpty()) {
            return new RisultatoStato("SCONOSCIUTO", "nessuna coltura associata alla stazione");
        }

        // Si parte dal "meno grave" e si tiene il peggiore man mano.
        // Se nessuna coltura dà un colore (tutti i sensori guasti) resta questo.
        RisultatoStato peggiore = new RisultatoStato("SCONOSCIUTO", "nessun sensore disponibile");
        for (Coltura coltura : colture) {
            peggiore = piuGrave(peggiore, statoColtura(misura, coltura));
        }
        return peggiore;
    }

    // ---------------------------------------------------------------
    // 2) LIVELLO COLTURA: il parametro peggiore per UNA coltura
    // ---------------------------------------------------------------
    // Contano: gelo, umidità del suolo, temperatura dell'aria.
    // Non contano l'NPK (è solo stimato dalla sonda) e il pH (tolto il 28/12).
    // Il pH resta visibile nella pagina della stazione e viene comunque passato all'AI.
    public RisultatoStato statoColtura(Misura misura, Coltura coltura) {

        List<RisultatoStato> risultati = new ArrayList<>();

        // Gelo per primo: a parità di colore (ROSSO) vince il primo della lista,
        // e il rischio gelo è l'avviso più importante da mostrare.
        // Si usa la temperatura del SUOLO perché il DHT11 non misura sotto 0 °C.
        Double tempSuolo = misura.getTemperaturaSuolo();
        if (tempSuolo != null && tempSuolo <= coltura.getTempGelo()) {
            risultati.add(new RisultatoStato("ROSSO",
                    "rischio gelo, temperatura del suolo " + numero(tempSuolo)
                            + " °C (soglia " + numero(coltura.getTempGelo()) + " °C)"));
        }

        risultati.add(controllaParametro("umidità del suolo", misura.getUmiditaSuolo(),
                coltura.getUmidSuoloMin(), coltura.getUmidSuoloMax()));
        risultati.add(controllaParametro("temperatura dell'aria", misura.getTemperaturaAria(),
                coltura.getTempAriaMin(), coltura.getTempAriaMax()));

        // Stesso meccanismo del livello stazione: si tiene il più grave.
        // SCONOSCIUTO (sensore guasto) non conta: resta solo se TUTTI sono sconosciuti (deciso il 21/11).
        RisultatoStato peggiore = new RisultatoStato("SCONOSCIUTO", "nessun sensore disponibile");
        for (RisultatoStato r : risultati) {
            peggiore = piuGrave(peggiore, r);
        }

        // Davanti alla frase si mette il nome della coltura: "Olivo: umidità del suolo ..."
        if (peggiore.causa() == null) {
            return peggiore;   // VERDE: niente da spiegare
        }
        return new RisultatoStato(peggiore.stato(), coltura.getNomeColtura() + ": " + peggiore.causa());
    }

    // ---------------------------------------------------------------
    // 3) LIVELLO PARAMETRO
    // ---------------------------------------------------------------

    // Colore di un parametro + frase, es. "umidità del suolo sotto il minimo (12, ideale 15–35)".
    private RisultatoStato controllaParametro(String nome, Double valore, double min, double max) {
        String stato = statoParametro(valore, min, max);

        // VERDE e SCONOSCIUTO non hanno una causa da mostrare.
        if (!stato.equals("GIALLO") && !stato.equals("ROSSO")) {
            return new RisultatoStato(stato, null);
        }

        String direzione = valore < min ? "sotto il minimo" : "sopra il massimo";
        String causa = nome + " " + direzione + " (" + numero(valore)
                + ", ideale " + numero(min) + "–" + numero(max) + ")";
        return new RisultatoStato(stato, causa);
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

    // ---------------------------------------------------------------
    // Funzioni di aiuto
    // ---------------------------------------------------------------

    // Restituisce il più grave tra due risultati. A parità tiene il primo (a).
    private RisultatoStato piuGrave(RisultatoStato a, RisultatoStato b) {
        return gravita(b.stato()) > gravita(a.stato()) ? b : a;
    }

    // Trasforma il colore in un numero, così i colori si possono confrontare con > e <.
    private int gravita(String stato) {
        return switch (stato) {
            case "ROSSO" -> 3;
            case "GIALLO" -> 2;
            case "VERDE" -> 1;
            default -> 0;      // SCONOSCIUTO
        };
    }

    // Scrive un numero senza zeri inutili: 12.0 → "12", 6.50 → "6.5".
    private String numero(double valore) {
        return BigDecimal.valueOf(valore).stripTrailingZeros().toPlainString();
    }
}
