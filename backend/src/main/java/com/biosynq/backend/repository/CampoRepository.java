package com.biosynq.backend.repository;

import com.biosynq.backend.entity.Campo;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

// legge e scrive sulla tabella "campi" (i grandi appezzamenti di terra su cui poggiano una o più stazioni di cui si conosce nome, perimetro, ecc)
public interface CampoRepository extends JpaRepository<Campo, Long> {

    // I campi di un utente in ordine alfabetico.
    // SELECT * FROM campi WHERE id_utente = ? ORDER BY nome_campo
    // Filtrare per id_utente è l'ISOLAMENTO: Mario non vede mai i campi di Luigi.
    List<Campo> findByIdUtenteOrderByNomeCampo(Long idUtente);

    // UN campo, ma solo se appartiene a quell'utente (vuoto → il service risponde 404).
    // SELECT * FROM campi WHERE id_campo = ? AND id_utente = ?
    Optional<Campo> findByIdCampoAndIdUtente(Long idCampo, Long idUtente);

    // L'utente ha già un campo con questo nome? IgnoreCase = "Vigneto" e "vigneto" contano come uguali.
    // SELECT COUNT(*) > 0 FROM campi WHERE id_utente = ? AND lower(nome_campo) = lower(?)
    // Serve alla CREAZIONE: niente due campi con lo stesso nome (confonderebbero la scelta del campo).
    boolean existsByIdUtenteAndNomeCampoIgnoreCase(Long idUtente, String nomeCampo);

    // Come sopra, ma senza contare il campo con quell'id (Not = "diverso da").
    // ... AND id_campo <> ?
    // Serve alla RINOMINA: se rinomino "Vigneto" in "VIGNETO" non deve trovare sé stesso come doppione.
    boolean existsByIdUtenteAndNomeCampoIgnoreCaseAndIdCampoNot(Long idUtente, String nomeCampo, Long idCampo);

    // Quanti campi ha l'utente.
    // SELECT COUNT(*) FROM campi WHERE id_utente = ?
    // Serve al limite del piano (max_campi): Free = 1 campo.
    long countByIdUtente(Long idUtente);
}
