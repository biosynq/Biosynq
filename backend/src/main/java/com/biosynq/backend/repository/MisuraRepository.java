package com.biosynq.backend.repository;

import com.biosynq.backend.entity.Misura;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;   // Per scrivere a mano una query che con il solo nome del metodo non si può fare.
import org.springframework.data.repository.query.Param; // Collega un parametro del metodo a un ":nome" dentro la query.

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;

// legge e scrive sulla tabella "misure" (i parametri che l'ESP misura)
public interface MisuraRepository extends JpaRepository<Misura, Long> {

    // L'ultima misura ricevuta da una stazione (per la carta della Home).
    // SELECT * FROM misure WHERE id_stazione = ? ORDER BY data_ricezione DESC LIMIT 1
    // Optional perché una stazione appena attivata potrebbe non aver ancora mandato misure.
    Optional<Misura> findFirstByIdStazioneOrderByDataRicezioneDesc(Long idStazione);

    // C'è già una misura di questa stazione con esattamente quest'ora? (true / false)
    // Serve a riconoscere i doppioni: la stazione rimanda una misura se non ha ricevuto la nostra conferma.
    boolean existsByIdStazioneAndDataRicezione(Long idStazione, OffsetDateTime dataRicezione);

    // Le ultime 2 misure ricevute da una stazione PRIMA di un certo istante, dalla più recente alla più vecchia.
    // SELECT * FROM misure WHERE id_stazione = ? AND data_ricezione < ? ORDER BY data_ricezione DESC LIMIT 2
    // Serve all'AI automatica: insieme alla misura appena arrivata formano le 3 letture consecutive
    // su cui si verifica che l'allerta (GIALLO o ROSSO) duri da almeno 3 letture uguali o peggiorative.
    List<Misura> findTop2ByIdStazioneAndDataRicezioneBeforeOrderByDataRicezioneDesc(Long idStazione, OffsetDateTime dataRicezione);

    // Quante letture "Misura ora" ha mandato la stazione DOPO un certo istante (es. da mezzanotte).
    // SELECT COUNT(*) FROM misure WHERE id_stazione = ? AND forzata = true AND data_ricezione > ?
    // Serve al limite giornaliero del piano (max_letture_forzate).
    long countByIdStazioneAndForzataTrueAndDataRicezioneAfter(Long idStazione, OffsetDateTime da);

    // Somma degli scatti del pluviometro ricevuti DOPO un certo istante (es. "24 ore fa").
    // I mm si calcolano poi nel service: scatti × mm_per_scatto della stazione.
    // Con il nome del metodo non si può fare una SOMMA, quindi la query la scriviamo noi con @Query.
    // Non è SQL ma JPQL: assomiglia all'SQL, però usa i nomi JAVA (classe Misura, campo idStazione)
    // invece di quelli del database (tabella misure, colonna id_stazione); Hibernate la traduce in SQL.
    // COALESCE(..., 0) = se non c'è nessuna misura SUM darebbe null: in quel caso restituisci 0.
    @Query("SELECT COALESCE(SUM(m.scatti), 0) FROM Misura m " +
           "WHERE m.idStazione = :idStazione AND m.dataRicezione > :da")
    long sommaScattiDopo(@Param("idStazione") Long idStazione, @Param("da") OffsetDateTime da);

    // Le misure di una stazione ricevute DOPO un certo istante, dalla più vecchia alla più nuova
    // (un grafico si legge da sinistra a destra). Serve al grafico delle 24 ore.
    // SELECT * FROM misure WHERE id_stazione = ? AND data_ricezione > ? ORDER BY data_ricezione
    List<Misura> findByIdStazioneAndDataRicezioneAfterOrderByDataRicezione(Long idStazione, OffsetDateTime da);

    // Le MEDIE GIORNALIERE di una stazione (grafici a 7 e 30 giorni, §3.9 del PDF): una riga per giorno.
    //
    // Qui scriviamo SQL VERO (nativeQuery = true), non JPQL, per una ragione:
    // il "giorno" deve essere quello ITALIANO. Gli orari sono salvati in UTC (D1), quindi una misura
    // delle 00:30 italiane risulta delle 23:30 del giorno prima. "AT TIME ZONE 'Europe/Rome'" la riporta
    // all'ora italiana prima di tagliarla al giorno, e JPQL questa istruzione non la conosce.
    //
    // Pezzi della query:
    //  - to_char(..., 'YYYY-MM-DD')  → il giorno come testo, es. "2026-11-25";
    //  - AVG(...)                    → media; ignora i null (un sensore guasto non abbassa la media);
    //  - CAST(... AS double precision) → AVG di una colonna intera (EC, NPK) darebbe un tipo "numeric":
    //                                   lo convertiamo in decimale normale, che in Java diventa Double;
    //  - SUM(scatti)                 → la pioggia del giorno si SOMMA, non si fa la media;
    //  - GROUP BY giorno             → raggruppa le righe dello stesso giorno (come in SQL all'università).
    // I nomi tra virgolette ("temperaturaAria") devono essere identici ai metodi dell'interfaccia
    // MediaGiornaliera qui sotto: senza virgolette PostgreSQL li scriverebbe tutti in minuscolo.
    @Query(nativeQuery = true, value =
            "SELECT to_char(data_ricezione AT TIME ZONE 'Europe/Rome', 'YYYY-MM-DD') AS \"giorno\", " +
            "       AVG(temperatura_aria)                     AS \"temperaturaAria\", " +
            "       AVG(umidita_aria)                         AS \"umiditaAria\", " +
            "       AVG(temperatura_suolo)                    AS \"temperaturaSuolo\", " +
            "       AVG(umidita_suolo)                        AS \"umiditaSuolo\", " +
            "       CAST(AVG(ec_suolo) AS double precision)   AS \"ecSuolo\", " +
            "       AVG(ph_suolo)                             AS \"phSuolo\", " +
            "       CAST(AVG(azoto) AS double precision)      AS \"azoto\", " +
            "       CAST(AVG(fosforo) AS double precision)    AS \"fosforo\", " +
            "       CAST(AVG(potassio) AS double precision)   AS \"potassio\", " +
            "       SUM(scatti)                               AS \"scatti\", " +
            // Forza della pioggia: la misura più piovosa del giorno (di solito = l'ora più piovosa)
            // e quante misure hanno visto pioggia (di solito = quante ore ha piovuto).
            "       CAST(MAX(scatti) AS bigint)               AS \"scattiMax\", " +
            "       COUNT(*) FILTER (WHERE scatti > 0)        AS \"misureConPioggia\" " +
            "FROM misure " +
            "WHERE id_stazione = :idStazione AND data_ricezione >= :da " +
            "GROUP BY 1 " +            // 1 = la prima colonna della SELECT, cioè il giorno
            "ORDER BY 1")
    List<MediaGiornaliera> medieGiornaliere(@Param("idStazione") Long idStazione, @Param("da") OffsetDateTime da);

    // La "forma" di una riga restituita da medieGiornaliere.
    // È un'interfaccia senza codice: Spring crea da solo un oggetto i cui metodi restituiscono
    // le colonne con lo stesso nome (getGiorno() → colonna "giorno", getScatti() → "scatti", ...).
    interface MediaGiornaliera {
        String getGiorno();
        Double getTemperaturaAria();
        Double getUmiditaAria();
        Double getTemperaturaSuolo();
        Double getUmiditaSuolo();
        Double getEcSuolo();
        Double getPhSuolo();
        Double getAzoto();
        Double getFosforo();
        Double getPotassio();
        Long getScatti();         // SUM di interi in PostgreSQL = bigint = Long in Java
        Long getScattiMax();      // la misura con più scatti del giorno
        Long getMisureConPioggia(); // COUNT in PostgreSQL = bigint
    }
}
