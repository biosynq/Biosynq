package com.biosynq.backend.service;

import com.biosynq.backend.repository.StazioneRepository;
import com.biosynq.backend.repository.UtenteRepository;
import org.springframework.stereotype.Service;

// Logica dei pacchetti che arrivano dalle stazioni ESP32 (registrazione, heartbeat, dati).
// Il controller riceverà il JSON e passerà qui il DTO: tutte le decisioni
// (chi è la stazione, il token è giusto?, cosa rispondere) si prendono in questa classe.
@Service
public class StazioneService {

    // Tabella "stazioni": cercare una stazione per MAC, crearla, aggiornarla.
    private final StazioneRepository stazioneRepository;

    // Tabella "utenti": capire a quale utente appartiene la stazione tramite l'api_key.
    private final UtenteRepository utenteRepository;

    // Iniezione delle dipendenze tramite costruttore: all'avvio Spring crea
    // i due repository e li passa qui. Noi non scriviamo mai "new StazioneService(...)".
    public StazioneService(StazioneRepository stazioneRepository,
                           UtenteRepository utenteRepository) {
        this.stazioneRepository = stazioneRepository;
        this.utenteRepository = utenteRepository;
    }
}
