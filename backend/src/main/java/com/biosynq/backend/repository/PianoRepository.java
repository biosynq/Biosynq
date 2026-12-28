package com.biosynq.backend.repository;

import com.biosynq.backend.entity.Piano;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

// serve a leggere e scrivere sulla tabella "piani" (Free e Pro, con i limiti di ognuno)
public interface PianoRepository extends JpaRepository<Piano, Long> {

    // cerca un piano dal nome, tipo "Free". Usiamo il nome e non l'id perché l'id lo sceglie
    // il database, mentre il nome è fisso e non si può ripetere (UNIQUE).
    // Spring legge il nome del metodo (findBy + Nome) e scrive lui la query:
    //   SELECT * FROM piani WHERE nome = ?
    // Optional perché il piano potrebbe non esserci: è una scatola che può essere vuota
    Optional<Piano> findByNome(String nome);
}
