package com.biosynq.backend.repository;

import com.biosynq.backend.entity.CodiceEmail;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.OffsetDateTime;
import java.util.Optional;

// legge e scrive sulla tabella "codici_email", cioè i codici dei link che mandiamo per email
public interface CodiceEmailRepository extends JpaRepository<CodiceEmail, Long> {

    // quando uno clicca il link cerchiamo il codice, però solo se è del tipo giusto:
    //   SELECT * FROM codici_email WHERE codice = ? AND tipo = ?
    // il tipo serve perché con un codice di conferma non si deve poter cambiare la password, e al contrario.
    // se l'Optional torna vuoto il service risponde "link non valido"
    Optional<CodiceEmail> findByCodiceAndTipo(String codice, String tipo);

    // quanti link di un certo tipo abbiamo mandato a un utente dopo un certo momento.
    // countBy fa contare invece di cercare, After vuol dire "dopo":
    //   SELECT COUNT(*) FROM codici_email WHERE id_utente = ? AND tipo = ? AND data_creazione > ?
    // ci serve per il limite sulle email, sennò chiunque potrebbe farcene mandare centinaia
    long countByIdUtenteAndTipoAndDataCreazioneAfter(Long idUtente, String tipo, OffsetDateTime da);
}
