package com.biosynq.backend.repository;

import com.biosynq.backend.entity.Misura;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;   // per scriverci la query a mano quando col nome del metodo non si riesce
import org.springframework.data.repository.query.Param; // collega un parametro del metodo al :nome che c'è nella query

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;

// legge e scrive sulla tabella "misure" (i parametri che l'ESP misura)
public interface MisuraRepository extends JpaRepository<Misura, Long> {

    // l'ultima misura arrivata da una stazione, ci serve per la carta della Home.
    // findFirst prende solo la prima riga, e con OrderBy...Desc la prima è la più recente:
    //   SELECT * FROM misure WHERE id_stazione = ? ORDER BY data_ricezione DESC LIMIT 1
    // Optional perché una stazione appena attivata magari non ha ancora mandato niente
    Optional<Misura> findFirstByIdStazioneOrderByDataRicezioneDesc(Long idStazione);

    // C'è già una misura di questa stazione con esattamente quest'ora? (true / false)
    // Serve a riconoscere i doppioni: la stazione rimanda una misura se non ha ricevuto la nostra conferma.
    boolean existsByIdStazioneAndDataRicezione(Long idStazione, OffsetDateTime dataRicezione);

    // Le ultime 2 misure ricevute da una stazione PRIMA di un certo istante, dalla più recente alla più vecchia.
    // SELECT * FROM misure WHERE id_stazione = ? AND data_ricezione < ? ORDER BY data_ricezione DESC LIMIT 2
    // Serve all'AI automatica: insieme alla misura appena arrivata formano le 3 letture consecutive
    // su cui si verifica che l'allerta (GIALLO o ROSSO) duri da almeno 3 letture uguali o peggiorative.
    List<Misura> findTop2ByIdStazioneAndDataRicezioneBeforeOrderByDataRicezioneDesc(Long idStazione, OffsetDateTime dataRicezione);

    // quante letture "Misura ora" ha mandato la stazione dopo un certo momento (di solito da mezzanotte).
    // ForzataTrue nel nome diventa "forzata = true":
    //   SELECT COUNT(*) FROM misure WHERE id_stazione = ? AND forzata = true AND data_ricezione > ?
    // ci serve per il limite al giorno del piano (max_letture_forzate)
    long countByIdStazioneAndForzataTrueAndDataRicezioneAfter(Long idStazione, OffsetDateTime da);

    // la somma degli scatti del pluviometro arrivati dopo un certo momento, tipo 24 ore fa.
    // i mm poi li calcola il service, moltiplicando gli scatti per mm_per_scatto della stazione.
    // una somma col nome del metodo non si può fare, quindi la query la scriviamo noi con @Query.
    // occhio che non è SQL ma JPQL: è quasi uguale, solo che usa i nomi di Java (la classe Misura,
    // il campo idStazione) e non quelli del database (tabella misure, colonna id_stazione).
    // poi Hibernate la traduce in SQL vero.
    // :idStazione e :da sono i "buchi" della query, li riempie @Param con i parametri del metodo.
    // COALESCE(..., 0) serve perché se non c'è nessuna misura SUM darebbe null, così invece torna 0
    @Query("SELECT COALESCE(SUM(m.scatti), 0) FROM Misura m " +
           "WHERE m.idStazione = :idStazione AND m.dataRicezione > :da")
    long sommaScattiDopo(@Param("idStazione") Long idStazione, @Param("da") OffsetDateTime da);

    // le misure di una stazione arrivate dopo un certo momento, per il grafico delle 24 ore.
    // in ordine dalla più vecchia alla più nuova, perché il grafico si legge da sinistra a destra
    //   SELECT * FROM misure WHERE id_stazione = ? AND data_ricezione > ? ORDER BY data_ricezione
    List<Misura> findByIdStazioneAndDataRicezioneAfterOrderByDataRicezione(Long idStazione, OffsetDateTime da);

    // Le medie di ogni giorno di una stazione, per i grafici a 7 e 30 giorni (§3.9 del PDF).
    // Esce una riga per ogni giorno.
    //
    // Qui scriviamo SQL vero e non JPQL (è quello che vuol dire nativeQuery = true), perché il giorno
    // deve essere quello italiano. Gli orari nel database sono in UTC, quindi una misura delle 00:30
    // in Italia risulta delle 23:30 del giorno prima. AT TIME ZONE 'Europe/Rome' la riporta all'ora
    // italiana prima di tagliarla al giorno, e in JPQL questa cosa non esiste.
    //
    // I pezzi della query, in ordine:
    // to_char(..., 'YYYY-MM-DD') trasforma la data in un testo tipo "2026-11-25", cioè il giorno.
    // AVG fa la media e salta i null, così un sensore guasto non abbassa la media.
    // CAST(... AS double precision) serve per EC e NPK: sono colonne di interi e la loro media uscirebbe
    // come tipo "numeric", noi la convertiamo in un decimale normale che in Java diventa Double.
    // SUM(scatti) perché la pioggia del giorno si somma, non ha senso farne la media.
    // GROUP BY mette insieme le righe dello stesso giorno, come le GROUP BY fatte a lezione.
    // I nomi tra virgolette ("temperaturaAria" ecc.) devono essere uguali ai metodi di MediaGiornaliera
    // qui sotto. Le virgolette servono perché sennò PostgreSQL li scrive tutti in minuscolo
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
            // per la forza della pioggia: MAX prende la misura più piovosa del giorno (di solito l'ora
            // in cui ha piovuto di più), COUNT FILTER conta solo le misure con pioggia (più o meno le ore)
            "       CAST(MAX(scatti) AS bigint)               AS \"scattiMax\", " +
            "       COUNT(*) FILTER (WHERE scatti > 0)        AS \"misureConPioggia\" " +
            "FROM misure " +
            "WHERE id_stazione = :idStazione AND data_ricezione >= :da " +
            "GROUP BY 1 " +            // 1 vuol dire la prima colonna della SELECT, quindi il giorno
            "ORDER BY 1")
    List<MediaGiornaliera> medieGiornaliere(@Param("idStazione") Long idStazione, @Param("da") OffsetDateTime da);

    // Com'è fatta una riga che esce da medieGiornaliere.
    // È un'interfaccia senza codice dentro: Spring crea da solo un oggetto e ogni metodo restituisce
    // la colonna con lo stesso nome. Quindi getGiorno() dà la colonna "giorno", getScatti() dà "scatti" e così via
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
        Long getScatti();         // Long perché in PostgreSQL la SUM di interi esce bigint, che in Java è Long
        Long getScattiMax();      // gli scatti della misura più piovosa del giorno
        Long getMisureConPioggia(); // anche COUNT esce bigint
    }
}
