package com.biosynq.backend.service;

import com.biosynq.backend.dto.CampoDto;
import com.biosynq.backend.entity.Campo;
import com.biosynq.backend.entity.Utente;
import com.biosynq.backend.repository.CampoRepository;
import com.biosynq.backend.repository.StazioneRepository;
import com.biosynq.backend.repository.UtenteRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.util.ArrayList;
import java.util.List;

// Gestione dei campi (appezzamenti) dal sito: elenco, crea, rinomina, elimina (FE-7).
// Ogni metodo riceve l'email dell'utente loggato (dal Principal) e lavora SOLO sui suoi campi.
@Service
public class CampoService {

    private final CampoRepository campoRepository;
    private final StazioneRepository stazioneRepository;
    private final UtenteRepository utenteRepository;
    private final PianoService pianoService;   // per il limite dei campi del piano

    public CampoService(CampoRepository campoRepository, StazioneRepository stazioneRepository,
                        UtenteRepository utenteRepository, PianoService pianoService) {
        this.campoRepository = campoRepository;
        this.stazioneRepository = stazioneRepository;
        this.utenteRepository = utenteRepository;
        this.pianoService = pianoService;
    }

    // Tutti i campi dell'utente, in ordine alfabetico, ognuno con il numero delle sue stazioni.
    public List<CampoDto> elenco(String email) {
        Utente utente = utenteDaEmail(email);
        List<CampoDto> risultato = new ArrayList<>();
        for (Campo campo : campoRepository.findByIdUtenteOrderByNomeCampo(utente.getIdUtente())) {
            risultato.add(creaDto(campo));
        }
        return risultato;
    }

    // Crea un campo nuovo. 403 se il piano non ne permette altri, 409 se ha già un campo con quel nome.
    public CampoDto crea(String email, String nome) {
        Utente utente = utenteDaEmail(email);
        String nomePulito = nome.trim();   // "  Vigneto " → "Vigneto"

        // LIMITE DEL PIANO (C11): Free = 1 campo, Pro = 999 (in pratica illimitati).
        // ">=" e non ">": con 1 campo già creato e limite 1, il nuovo sarebbe il 2° → rifiuta.
        // 403 Forbidden = "sei entrato, ma questo non ti è permesso" (diverso dal 409 del nome doppione,
        // così il sito può mostrare due messaggi diversi).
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
        // save su un oggetto SENZA id = INSERT; il database genera id_campo e ce lo restituisce.
        return creaDto(campoRepository.save(campo));
    }

    // Cambia il nome di un campo. 404 se il campo non è suo, 409 se il nome è già usato da un altro suo campo.
    public CampoDto rinomina(String email, Long idCampo, String nome) {
        Utente utente = utenteDaEmail(email);
        Campo campo = campoDellUtente(utente, idCampo);
        String nomePulito = nome.trim();

        if (campoRepository.existsByIdUtenteAndNomeCampoIgnoreCaseAndIdCampoNot(
                utente.getIdUtente(), nomePulito, idCampo)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "hai già un campo con questo nome");
        }

        campo.setNomeCampo(nomePulito);
        // save su un oggetto CON id = UPDATE (come per la chiave rigenerata).
        return creaDto(campoRepository.save(campo));
    }

    // Elimina un campo. 404 se non è suo, 409 se dentro ci sono ancora stazioni.
    // Il controllo lo farebbe anche il database (le stazioni puntano al campo), ma darebbe un errore 500
    // poco chiaro: controllando prima possiamo rispondere con un messaggio comprensibile.
    public void elimina(String email, Long idCampo) {
        Utente utente = utenteDaEmail(email);
        Campo campo = campoDellUtente(utente, idCampo);

        if (stazioneRepository.countByIdCampo(idCampo) > 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "il campo contiene ancora delle stazioni: spostale prima in un altro campo");
        }

        campoRepository.delete(campo);
    }

    // ---- pezzi in comune ----

    // Trasforma la riga del database nel JSON per il sito, contando le stazioni del campo.
    private CampoDto creaDto(Campo campo) {
        long numeroStazioni = stazioneRepository.countByIdCampo(campo.getIdCampo());
        return new CampoDto(campo.getIdCampo(), campo.getNomeCampo(), numeroStazioni);
    }

    // Il campo con quell'id, ma solo se è dell'utente: altrimenti 404
    // (non 403: chi prova id a caso non deve nemmeno sapere che il campo esiste).
    private Campo campoDellUtente(Utente utente, Long idCampo) {
        return campoRepository.findByIdCampoAndIdUtente(idCampo, utente.getIdUtente())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "campo non trovato"));
    }

    // Stesso pezzo di StazioneWebService: dall'email (Principal) all'utente.
    private Utente utenteDaEmail(String email) {
        return utenteRepository.findByEmail(email)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "utente non trovato"));
    }
}
