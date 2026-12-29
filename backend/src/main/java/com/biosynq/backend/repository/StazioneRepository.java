package com.biosynq.backend.repository;

import com.biosynq.backend.entity.Stazione;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

// legge e scrive sulla tabella "stazioni" (posizione della stazione, utente a cui è associata e altre info come mm per scatto ecc)
public interface StazioneRepository extends JpaRepository<Stazione, Long> {

    // Come findById, ma blocca la riga fino alla fine della transazione (SELECT ... FOR UPDATE).
    // Due pacchetti contemporanei della stessa stazione vengono elaborati uno alla volta,
    // così una misura inviata di nuovo non viene salvata due volte.
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT s FROM Stazione s WHERE s.idStazione = :idStazione")
    Optional<Stazione> trovaEBlocca(@Param("idStazione") Long idStazione);

    // Cerca una stazione dal MAC: se esiste già, la registrazione riusa la stessa riga.
    // SELECT * FROM stazioni WHERE mac = ?
    Optional<Stazione> findByMac(String mac);

    // Le stazioni di un utente in un certo stato di registrazione, in ordine di id (la più vecchia per prima).
    // SELECT * FROM stazioni WHERE id_utente = ? AND stato_registrazione = ? ORDER BY id_stazione
    // Serve alla Home, con "ATTIVA". È anche l'ISOLAMENTO tra utenti:
    // filtrando per id_utente, Mario non riceve mai le stazioni di Luigi.
    List<Stazione> findByIdUtenteAndStatoRegistrazioneOrderByIdStazione(Long idUtente, String statoRegistrazione);

    // UNA stazione, ma solo se appartiene a quell'utente.
    // SELECT * FROM stazioni WHERE id_stazione = ? AND id_utente = ?
    // Serve alla pagina della stazione: se Mario scrive nell'indirizzo l'id di una stazione di Luigi,
    // la scatola resta vuota e il service risponde 404, come se la stazione non esistesse.
    Optional<Stazione> findByIdStazioneAndIdUtente(Long idStazione, Long idUtente);

    // Quante stazioni stanno in quel campo (di qualsiasi stato: attive o in pausa).
    // SELECT COUNT(*) FROM stazioni WHERE id_campo = ?
    // Serve alla pagina dei campi ("3 stazioni") e a impedire di eliminare un campo non vuoto.
    long countByIdCampo(Long idCampo);

    // Quante stazioni dell'utente sono già state attivate (cioè NON sono in attesa).
    // SELECT COUNT(*) FROM stazioni WHERE id_utente = ? AND stato_registrazione <> ?
    // Serve al limite del piano (max_stazioni). Le IN_ATTESA non contano: si registrano da sole
    // dalla scheda e non si possono impedire; il limite si controlla quando l'utente ne ATTIVA una.
    long countByIdUtenteAndStatoRegistrazioneNot(Long idUtente, String statoRegistrazione);
}