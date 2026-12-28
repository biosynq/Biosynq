package com.biosynq.backend.repository;

import com.biosynq.backend.entity.Campo;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

// legge e scrive sulla tabella "campi" (i grandi appezzamenti di terra su cui poggiano una o più stazioni di cui si conosce nome, perimetro, ecc)
public interface CampoRepository extends JpaRepository<Campo, Long> {

    // tutti i campi di un utente, in ordine alfabetico:
    //   SELECT * FROM campi WHERE id_utente = ? ORDER BY nome_campo
    // il filtro su id_utente è quello che tiene separati gli utenti: Mario non vede i campi di Luigi
    List<Campo> findByIdUtenteOrderByNomeCampo(Long idUtente);

    // un campo solo, ma solo se è di quell'utente. Se non lo trova il service risponde 404
    //   SELECT * FROM campi WHERE id_campo = ? AND id_utente = ?
    Optional<Campo> findByIdCampoAndIdUtente(Long idCampo, Long idUtente);

    // l'utente ha già un campo con questo nome? existsBy risponde solo true o false.
    // IgnoreCase fa contare "Vigneto" e "vigneto" come uguali:
    //   SELECT COUNT(*) > 0 FROM campi WHERE id_utente = ? AND lower(nome_campo) = lower(?)
    // lo usiamo quando si crea un campo, perché due campi con lo stesso nome si confonderebbero
    boolean existsByIdUtenteAndNomeCampoIgnoreCase(Long idUtente, String nomeCampo);

    // come quello sopra, però senza contare il campo con quell'id (Not vuol dire "diverso da"):
    //   ... AND id_campo <> ?
    // serve quando si rinomina: se cambio "Vigneto" in "VIGNETO" non deve trovare sé stesso come doppione
    boolean existsByIdUtenteAndNomeCampoIgnoreCaseAndIdCampoNot(Long idUtente, String nomeCampo, Long idCampo);

    // quanti campi ha l'utente:
    //   SELECT COUNT(*) FROM campi WHERE id_utente = ?
    // ci serve per il limite del piano (max_campi), col Free se ne può avere uno solo
    long countByIdUtente(Long idUtente);
}
