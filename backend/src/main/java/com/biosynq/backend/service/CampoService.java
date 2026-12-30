package com.biosynq.backend.service;

import com.biosynq.backend.dto.CampoDto;
import com.biosynq.backend.dto.PerimetroDto;
import com.biosynq.backend.entity.Campo;
import com.biosynq.backend.entity.Utente;
import com.biosynq.backend.repository.CampoRepository;
import com.biosynq.backend.repository.StazioneRepository;
import com.biosynq.backend.repository.UtenteRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.JsonNode;       // un pezzo di JSON già letto, ci si può navigare dentro
import tools.jackson.databind.ObjectMapper;   // quello che converte da e verso JSON in Spring (lo usa anche Mirko)

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

// Tutto quello che si fa sui campi dal sito: elenco, creare, rinominare, eliminare, disegnare il perimetro (FE-7).
// Ogni metodo riceve l'email di chi ha fatto il login (arriva dal Principal nel controller)
// e lavora solo sui campi di quell'utente
@Service
public class CampoService {

    private final CampoRepository campoRepository;
    private final StazioneRepository stazioneRepository;
    private final UtenteRepository utenteRepository;
    private final PianoService pianoService;   // ci serve per sapere quanti campi permette il piano
    private final ObjectMapper objectMapper;   // per scrivere e rileggere il GeoJSON del perimetro

    public CampoService(CampoRepository campoRepository, StazioneRepository stazioneRepository,
                        UtenteRepository utenteRepository, PianoService pianoService,
                        ObjectMapper objectMapper) {
        this.campoRepository = campoRepository;
        this.stazioneRepository = stazioneRepository;
        this.utenteRepository = utenteRepository;
        this.pianoService = pianoService;
        this.objectMapper = objectMapper;
    }

    // tutti i campi dell'utente in ordine alfabetico, ognuno col numero delle sue stazioni.
    // il for scorre le righe trovate e le trasforma una a una in CampoDto
    public List<CampoDto> elenco(String email) {
        Utente utente = utenteDaEmail(email);
        List<CampoDto> risultato = new ArrayList<>();
        for (Campo campo : campoRepository.findByIdUtenteOrderByNomeCampo(utente.getIdUtente())) {
            risultato.add(creaDto(campo));
        }
        return risultato;
    }

    // crea un campo nuovo. Risponde 403 se il piano non ne permette altri, 409 se c'è già un campo con quel nome
    public CampoDto crea(String email, String nome) {
        Utente utente = utenteDaEmail(email);
        String nomePulito = nome.trim();   // trim toglie gli spazi all'inizio e alla fine

        // il limite del piano: col Free si può avere 1 campo, col Pro 999 (praticamente senza limite).
        // usiamo >= e non > perché se ne ha già 1 e il limite è 1, quello nuovo sarebbe il secondo e va rifiutato.
        // 403 (Forbidden) vuol dire "sei entrato, ma questa cosa non puoi farla". È diverso dal 409 del nome
        // doppione, così il sito può far vedere due messaggi diversi
        int maxCampi = pianoService.pianoAttivo(utente.getIdUtente()).getMaxCampi();
        if (campoRepository.countByIdUtente(utente.getIdUtente()) >= maxCampi) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "limite di campi del piano raggiunto");
        }

        if (campoRepository.existsByIdUtenteAndNomeCampoIgnoreCase(utente.getIdUtente(), nomePulito)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "hai già un campo con questo nome");
        }

        Campo campo = new Campo();
        campo.setIdUtente(utente.getIdUtente());
        campo.setNomeCampo(nomePulito);
        // save su un oggetto che non ha ancora l'id fa una INSERT. L'id_campo lo crea il database e ce lo restituisce
        return creaDto(campoRepository.save(campo));
    }

    // cambia il nome di un campo. 404 se il campo non è dell'utente, 409 se il nome ce l'ha già un altro suo campo
    public CampoDto rinomina(String email, Long idCampo, String nome) {
        Utente utente = utenteDaEmail(email);
        Campo campo = campoDellUtente(utente, idCampo);
        String nomePulito = nome.trim();

        if (campoRepository.existsByIdUtenteAndNomeCampoIgnoreCaseAndIdCampoNot(
                utente.getIdUtente(), nomePulito, idCampo)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "hai già un campo con questo nome");
        }

        campo.setNomeCampo(nomePulito);
        // stavolta l'oggetto ha già l'id, quindi save fa una UPDATE e non una INSERT
        return creaDto(campoRepository.save(campo));
    }

    // elimina un campo. 404 se non è dell'utente, 409 se dentro ci sono ancora delle stazioni.
    // Il controllo delle stazioni lo farebbe pure il database (le stazioni puntano al campo), però darebbe
    // un errore 500 che non si capisce. Controllando prima noi possiamo dare un messaggio chiaro
    public void elimina(String email, Long idCampo) {
        Utente utente = utenteDaEmail(email);
        Campo campo = campoDellUtente(utente, idCampo);

        if (stazioneRepository.countByIdCampo(idCampo) > 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "il campo contiene ancora delle stazioni: spostale prima in un altro campo");
        }

        campoRepository.delete(campo);
    }

    // salva il perimetro disegnato sulla mappa, o lo sostituisce se ce n'era già uno. 404 se il campo non è suo.
    // i controlli sui punti (da 3 a 100, lat e lng giusti) li ha già fatti Valid nel controller
    public CampoDto salvaPerimetro(String email, Long idCampo, List<PerimetroDto.Punto> punti) {
        Utente utente = utenteDaEmail(email);
        Campo campo = campoDellUtente(utente, idCampo);

        campo.setPerimetro(aGeoJson(punti));
        return creaDto(campoRepository.save(campo));   // ha l'id, quindi UPDATE
    }

    // da qui in giù i pezzi usati dai metodi sopra (private: si usano solo dentro questa classe)

    // trasforma la riga del database nel DTO da mandare al sito, e intanto conta le stazioni del campo
    private CampoDto creaDto(Campo campo) {
        long numeroStazioni = stazioneRepository.countByIdCampo(campo.getIdCampo());
        return new CampoDto(campo.getIdCampo(), campo.getNomeCampo(), numeroStazioni,
                daGeoJson(campo.getPerimetro()));
    }

    // Prende gli angoli arrivati dal sito e li trasforma nel testo GeoJSON che salviamo nella colonna perimetro.
    // Con 3 angoli A, B, C viene fuori così:
    //   {"type":"Polygon","coordinates":[[ [lngA,latA], [lngB,latB], [lngC,latC], [lngA,latA] ]]}
    // Due cose del GeoJSON da ricordarsi. Ogni punto è [longitudine, latitudine], cioè al contrario di Leaflet.
    // E il contorno deve essere chiuso, quindi l'ultimo punto è uguale al primo.
    // Le parentesi sono doppie [[ ]] perché un poligono potrebbe avere anche dei buchi (altri contorni),
    // ma noi ne usiamo sempre uno solo
    private String aGeoJson(List<PerimetroDto.Punto> punti) {
        List<List<Double>> contorno = new ArrayList<>();
        for (PerimetroDto.Punto p : punti) {
            contorno.add(List.of(p.lng(), p.lat()));
        }
        contorno.add(contorno.get(0));   // rimettiamo il primo punto in fondo per chiudere il contorno

        Map<String, Object> geoJson = Map.of(
                "type", "Polygon",
                "coordinates", List.of(contorno));
        return objectMapper.writeValueAsString(geoJson);   // trasforma la mappa Java in testo JSON
    }

    // il contrario di quello sopra: dal GeoJSON del database tira fuori gli angoli per il sito.
    // se il campo non ha ancora un perimetro restituisce null
    private List<PerimetroDto.Punto> daGeoJson(String testo) {
        if (testo == null) {
            return null;
        }
        // readTree legge il testo come un albero, e con .get("coordinates").get(0) prendiamo il primo contorno (l'unico)
        JsonNode contorno = objectMapper.readTree(testo).get("coordinates").get(0);
        List<PerimetroDto.Punto> punti = new ArrayList<>();
        // ci fermiamo a size() - 1 per saltare l'ultimo punto, che è la copia del primo e al sito non serve
        for (int i = 0; i < contorno.size() - 1; i++) {
            JsonNode punto = contorno.get(i);
            // in GeoJSON la latitudine è in posizione 1 e la longitudine in posizione 0
            punti.add(new PerimetroDto.Punto(punto.get(1).asDouble(), punto.get(0).asDouble()));
        }
        return punti;
    }

    // il campo con quell'id, ma solo se è dell'utente, sennò 404.
    // Non 403, perché chi prova id a caso non deve neanche capire che quel campo esiste
    private Campo campoDellUtente(Utente utente, Long idCampo) {
        return campoRepository.findByIdCampoAndIdUtente(idCampo, utente.getIdUtente())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "campo non trovato"));
    }

    // dall'email (quella del Principal) troviamo l'utente. C'è uguale anche in StazioneWebService
    private Utente utenteDaEmail(String email) {
        return utenteRepository.findByEmail(email)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "utente non trovato"));
    }
}
