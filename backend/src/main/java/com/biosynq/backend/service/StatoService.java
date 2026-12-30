package com.biosynq.backend.service;

import com.biosynq.backend.entity.Coltura;
import com.biosynq.backend.entity.Misura;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

// Calcola il colore di una stazione (VERDE, GIALLO, ROSSO o SCONOSCIUTO) confrontando l'ultima misura
// con le soglie delle sue colture, e scrive anche la frase che spiega il perché (causa_stato).
// Il colore lo decide solo il backend, così il sito e l'AI vedono sempre lo stesso.
// Lo usa StazioneService appena ha salvato una misura: chiama statoStazione(misura, colture)
// e poi mette stato e causa nella stazione.
// Il calcolo va su tre livelli, dal più grande al più piccolo: stazione, coltura, singolo parametro
@Service
public class StatoService {

    // il risultato di un controllo: il colore e la frase che lo spiega (null se va tutto bene).
    // è un record, quindi costruttore e getter li scrive Java e si leggono con r.stato() e r.causa(), senza get
    public record RisultatoStato(String stato, String causa) {}

    // Livello stazione: il colore della stazione è il peggiore tra quelli delle sue colture
    public RisultatoStato statoStazione(Misura misura, List<Coltura> colture) {

        // se la stazione non ha ancora colture (magari è appena stata collegata) non c'è niente con cui confrontare
        if (colture.isEmpty()) {
            return new RisultatoStato("SCONOSCIUTO", "nessuna coltura associata alla stazione");
        }

        // partiamo dal meno grave e man mano teniamo il peggiore.
        // se nessuna coltura riesce a dare un colore (sensori tutti guasti) resta questo
        RisultatoStato peggiore = new RisultatoStato("SCONOSCIUTO", "nessun sensore disponibile");
        for (Coltura coltura : colture) {
            peggiore = piuGrave(peggiore, statoColtura(misura, coltura));
        }
        return peggiore;
    }

    // Livello coltura: per una coltura il colore è quello del parametro messo peggio.
    // Contano il gelo, l'umidità del suolo e la temperatura dell'aria.
    // L'NPK non conta perché la sonda lo stima soltanto, e il pH l'abbiamo tolto dal colore a fine dicembre.
    // Il pH però si vede lo stesso nella pagina della stazione e lo passiamo comunque all'AI
    public RisultatoStato statoColtura(Misura misura, Coltura coltura) {

        List<RisultatoStato> risultati = new ArrayList<>();

        // il gelo lo controlliamo per primo, perché se più parametri sono rossi vince il primo della lista,
        // e il rischio gelo è l'avviso più importante da far vedere.
        // usiamo la temperatura del suolo perché il DHT11 (il sensore dell'aria) sotto 0 °C non misura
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

        // come per la stazione teniamo il più grave.
        // SCONOSCIUTO (sensore guasto) non pesa, resta solo se sono sconosciuti tutti quanti
        RisultatoStato peggiore = new RisultatoStato("SCONOSCIUTO", "nessun sensore disponibile");
        for (RisultatoStato r : risultati) {
            peggiore = piuGrave(peggiore, r);
        }

        // davanti alla frase mettiamo il nome della coltura, tipo "Olivo: umidità del suolo ..."
        if (peggiore.causa() == null) {
            return peggiore;   // è verde, non c'è niente da spiegare
        }
        return new RisultatoStato(peggiore.stato(), coltura.getNomeColtura() + ": " + peggiore.causa());
    }

    // Livello parametro

    // il colore di un parametro con la sua frase, tipo "umidità del suolo sotto il minimo (12, ideale 15–35)"
    private RisultatoStato controllaParametro(String nome, Double valore, double min, double max) {
        String stato = statoParametro(valore, min, max);

        // se è verde o sconosciuto non c'è una causa da far vedere
        if (!stato.equals("GIALLO") && !stato.equals("ROSSO")) {
            return new RisultatoStato(stato, null);
        }

        String direzione = valore < min ? "sotto il minimo" : "sopra il massimo";
        String causa = nome + " " + direzione + " (" + numero(valore)
                + ", ideale " + numero(min) + "–" + numero(max) + ")";
        return new RisultatoStato(stato, causa);
    }

    // Il colore di un parametro rispetto ai suoi valori ideali, da min a max.
    // Se sta dentro è verde. Se è fuori ma di poco, fino a un quarto della larghezza del range, è giallo.
    // Più fuori di così è rosso.
    // Per esempio l'umidità ideale 15–35 è larga 20, quindi è gialla fino a 5 punti fuori (tra 10 e 15 o tra 35 e 40)
    private String statoParametro(Double valore, double min, double max) {

        // sensore guasto, la stazione ha mandato null. Non sapendo il valore
        // non possiamo dire né che va bene né che va male
        if (valore == null) {
            return "SCONOSCIUTO";
        }

        if (valore >= min && valore <= max) {
            return "VERDE";
        }

        // quanto è fuori, cioè la distanza dal limite che ha superato (sotto il min o sopra il max)
        double distanza = valore < min ? min - valore : valore - max;
        double ampiezza = max - min;

        if (distanza <= ampiezza / 4) {
            return "GIALLO";
        }
        return "ROSSO";
    }

    // Funzioni di aiuto

    // il più grave tra due risultati, se sono uguali resta a
    private RisultatoStato piuGrave(RisultatoStato a, RisultatoStato b) {
        return gravita(b.stato()) > gravita(a.stato()) ? b : a;
    }

    // trasforma il colore in un numero, così i colori si possono confrontare con > e <.
    // è uno switch scritto in modo corto: per ogni case la freccia dice cosa restituire
    private int gravita(String stato) {
        return switch (stato) {
            case "ROSSO" -> 3;
            case "GIALLO" -> 2;
            case "VERDE" -> 1;
            default -> 0;      // qui ci finisce SCONOSCIUTO
        };
    }

    // scrive il numero senza gli zeri inutili, così 12.0 diventa "12" e 6.50 diventa "6.5"
    private String numero(double valore) {
        return BigDecimal.valueOf(valore).stripTrailingZeros().toPlainString();
    }
}
