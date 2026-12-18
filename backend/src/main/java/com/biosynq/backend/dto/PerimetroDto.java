package com.biosynq.backend.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;

// Il JSON che React manda per SALVARE il perimetro di un campo (gli angoli cliccati sulla mappa, in ordine):
//   { "punti": [ { "lat": 41.12, "lng": 16.87 }, { "lat": 41.13, "lng": 16.88 }, ... ] }
// lat/lng è lo stesso formato che Leaflet ci dà al clic, così il sito non deve convertire niente.
// Nel database invece salviamo GeoJSON (impegno in 02): la conversione la fa CampoService.
public record PerimetroDto(

        // Almeno 3 angoli (con 2 è una linea, non un'area). Massimo 100: un tetto contro richieste enormi.
        // @Valid davanti a Punto = "controlla anche le regole DENTRO ogni punto".
        @NotNull(message = "mancano i punti del perimetro")
        @Size(min = 3, max = 100, message = "il perimetro deve avere da 3 a 100 angoli")
        List<@Valid Punto> punti
) {

    // Un angolo del perimetro. È un record "dentro" un altro record: si usa come PerimetroDto.Punto.
    // Latitudine tra -90 e 90, longitudine tra -180 e 180: fuori da lì non è un punto della Terra.
    public record Punto(
            @NotNull @DecimalMin("-90") @DecimalMax("90") Double lat,
            @NotNull @DecimalMin("-180") @DecimalMax("180") Double lng
    ) {}
}
