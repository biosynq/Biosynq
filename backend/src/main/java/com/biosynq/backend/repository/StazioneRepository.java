package com.biosynq.backend.repository;

import com.biosynq.backend.entity.Stazione;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;  // Una "scatola" che può contenere la stazione oppure essere vuota.

// legge e scrive sulla tabella "stazioni" (posizione della stazione, utente a cui è associata e altre info come mm per scatto ecc)
public interface StazioneRepository extends JpaRepository<Stazione, Long> {

    // Cerca la stazione con quel MAC (diventa: SELECT * FROM stazioni WHERE mac = ?).
    // Serve alla registrazione: se il MAC esiste già si riusa la stessa stazione, altrimenti se ne crea una nuova.
    // Optional perché la stazione potrebbe non esserci (prima registrazione di quella scheda).
    Optional<Stazione> findByMac(String mac);

    // Le stazioni di un utente in un certo stato di registrazione, in ordine di id (la più vecchia per prima).
    // SELECT * FROM stazioni WHERE id_utente = ? AND stato_registrazione = ? ORDER BY id_stazione
    // Serve alla Home, con "ATTIVA". È anche l'ISOLAMENTO tra utenti:
    // filtrando per id_utente, Mario non riceve mai le stazioni di Luigi.
    List<Stazione> findByIdUtenteAndStatoRegistrazioneOrderByIdStazione(Long idUtente, String statoRegistrazione);
}