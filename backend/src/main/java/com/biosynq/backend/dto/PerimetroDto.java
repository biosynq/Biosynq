package com.biosynq.backend.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;

// Quello che il sito manda per salvare il perimetro di un campo, cioè gli angoli
// che l'utente ha cliccato sulla mappa, in ordine:
//   { "punti": [ { "lat": 41.12, "lng": 16.87 }, { "lat": 41.13, "lng": 16.88 }, ... ] }
// Usiamo lat/lng perché è il formato che Leaflet ci dà quando si clicca, così il sito non converte niente.
// Nel database però salviamo in GeoJSON (l'avevamo promesso nel documento),
// e la conversione la fa CampoService
public record PerimetroDto(

        // ci vogliono almeno 3 angoli, con 2 viene una linea e non un'area.
        // massimo 100, giusto per non accettare richieste esagerate.
        // il @Valid dentro List<> dice a Spring di controllare anche le regole dentro ogni Punto
        @NotNull(message = "mancano i punti del perimetro")
        @Size(min = 3, max = 100, message = "il perimetro deve avere da 3 a 100 angoli")
        List<@Valid Punto> punti
) {

    // Un angolo del perimetro. È un record dentro un altro record, da fuori si scrive PerimetroDto.Punto.
    // NotNull: il numero deve esserci. DecimalMin e DecimalMax: il numero deve stare tra questi due valori.
    // La latitudine va da -90 a 90 e la longitudine da -180 a 180, fuori non è un punto della Terra
    public record Punto(
            @NotNull @DecimalMin("-90") @DecimalMax("90") Double lat,
            @NotNull @DecimalMin("-180") @DecimalMax("180") Double lng
    ) {}
}
