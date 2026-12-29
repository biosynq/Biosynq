package com.biosynq.backend.service;

import com.biosynq.backend.entity.Piano;
import com.biosynq.backend.repository.AbbonamentoRepository;
import com.biosynq.backend.repository.PianoRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

// Risponde alla domanda "che piano ha questo utente?" (Free o Pro) per gli altri service.
// Serve per i limiti (quanti campi, quante stazioni, quanti giorni di storico),
// così la ricerca la scriviamo qui una volta e basta
@Service
public class PianoService {

    // il piano da usare se l'utente non ha un abbonamento attivo. Non dovrebbe succedere,
    // perché quando uno si registra gli creiamo sempre l'abbonamento Free
    private static final String PIANO_DI_RISERVA = "Free";

    private final AbbonamentoRepository abbonamentoRepository;
    private final PianoRepository pianoRepository;

    // i due repository ce li passa Spring
    public PianoService(AbbonamentoRepository abbonamentoRepository, PianoRepository pianoRepository) {
        this.abbonamentoRepository = abbonamentoRepository;
        this.pianoRepository = pianoRepository;
    }

    // Il piano dell'abbonamento attivo dell'utente, e se non ne ha uno il Free che è il più prudente.
    // Si va in due passi: prima cerchiamo l'abbonamento ATTIVO dell'utente, poi da lì il suo piano
    // (come in profiloConPiano di UtenteService).
    // flatMap: se l'abbonamento c'è, cerca il piano con il suo id. Se non c'è resta tutto vuoto.
    // orElseGet: se alla fine è vuoto prende il Free. Abbiamo usato orElseGet e non orElse perché così
    // la query del Free parte solo quando serve davvero, con orElse partirebbe sempre.
    // orElseThrow: se manca pure il Free nel database c'è un problema serio, e rispondiamo 500
    public Piano pianoAttivo(Long idUtente) {
        return abbonamentoRepository.findByIdUtenteAndStato(idUtente, "ATTIVO")
                .flatMap(abbonamento -> pianoRepository.findById(abbonamento.getIdPiano()))
                .orElseGet(() -> pianoRepository.findByNome(PIANO_DI_RISERVA)
                        .orElseThrow(() -> new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "piano Free mancante")));
    }
}
