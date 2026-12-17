package com.biosynq.backend.service;

import com.biosynq.backend.entity.Piano;
import com.biosynq.backend.repository.AbbonamentoRepository;
import com.biosynq.backend.repository.PianoRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

// I piani (Free e Pro, C11) visti dagli altri service: "che piano ha questo utente?".
// Serve ai controlli dei limiti (campi, stazioni, giorni di storico): la ricerca è scritta qui una volta sola.
@Service
public class PianoService {

    // Il piano di riserva se l'utente non ha un abbonamento ATTIVO (non dovrebbe succedere:
    // dal 16/12 la registrazione crea sempre l'abbonamento Free).
    private static final String PIANO_DI_RISERVA = "Free";

    private final AbbonamentoRepository abbonamentoRepository;
    private final PianoRepository pianoRepository;

    public PianoService(AbbonamentoRepository abbonamentoRepository, PianoRepository pianoRepository) {
        this.abbonamentoRepository = abbonamentoRepository;
        this.pianoRepository = pianoRepository;
    }

    // Il piano dell'abbonamento ATTIVO dell'utente; se non ne ha uno, il Free (il più prudente).
    // Stessi due passi di profiloConPiano in UtenteService: utente → abbonamento ATTIVO → piano.
    // orElseGet invece di orElse: la ricerca del Free parte SOLO se la prima scatola è vuota
    // (con orElse la query del Free partirebbe sempre, anche quando non serve).
    public Piano pianoAttivo(Long idUtente) {
        return abbonamentoRepository.findByIdUtenteAndStato(idUtente, "ATTIVO")
                .flatMap(abbonamento -> pianoRepository.findById(abbonamento.getIdPiano()))
                .orElseGet(() -> pianoRepository.findByNome(PIANO_DI_RISERVA)
                        .orElseThrow(() -> new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "piano Free mancante")));
    }
}
