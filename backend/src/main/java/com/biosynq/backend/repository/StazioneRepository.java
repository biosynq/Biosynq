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

    // le stazioni di un utente che sono in un certo stato di registrazione, in ordine di id
    // (quindi la più vecchia per prima)
    //   SELECT * FROM stazioni WHERE id_utente = ? AND stato_registrazione = ? ORDER BY id_stazione
    // lo usa la Home passando "ATTIVA". Il filtro su id_utente è anche quello che separa gli utenti,
    // così Mario non riceve mai le stazioni di Luigi
    List<Stazione> findByIdUtenteAndStatoRegistrazioneOrderByIdStazione(Long idUtente, String statoRegistrazione);

    // una stazione sola, ma solo se è di quell'utente
    //   SELECT * FROM stazioni WHERE id_stazione = ? AND id_utente = ?
    // serve alla pagina della stazione. Se Mario prova a scrivere nell'indirizzo l'id di una stazione
    // di Luigi, l'Optional torna vuoto e il service risponde 404, come se la stazione non ci fosse proprio
    Optional<Stazione> findByIdStazioneAndIdUtente(Long idStazione, Long idUtente);

    // quante stazioni ci sono in quel campo, in qualsiasi stato (attive o in pausa)
    //   SELECT COUNT(*) FROM stazioni WHERE id_campo = ?
    // serve alla pagina dei campi per scrivere "3 stazioni", e per non far eliminare un campo che non è vuoto
    long countByIdCampo(Long idCampo);

    // quante stazioni dell'utente sono già state attivate, cioè tutte quelle che non sono in attesa
    //   SELECT COUNT(*) FROM stazioni WHERE id_utente = ? AND stato_registrazione <> ?
    // ci serve per il limite del piano (max_stazioni). Quelle IN_ATTESA non le contiamo perché si
    // registrano da sole appena accendi la scheda e non possiamo bloccarle, quindi il limite
    // lo controlliamo quando l'utente ne attiva una
    long countByIdUtenteAndStatoRegistrazioneNot(Long idUtente, String statoRegistrazione);
}