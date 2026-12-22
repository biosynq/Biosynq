package com.biosynq.backend.entity;

import jakarta.persistence.*;       // Importa le annotazioni e le classi JPA per gestire il collegamento tra Java e database.
import lombok.Data;                 // Importa @Data di Lombok, che genera automaticamente getter, setter, toString(), equals() e hashCode().
import org.hibernate.annotations.DynamicUpdate;
import java.math.BigDecimal;        // Importa BigDecimal, utilizzato per rappresentare numeri decimali con precisione.
import java.time.OffsetDateTime;    // Importa OffsetDateTime, utilizzato per gestire date e orari comprensivi di fuso orario.

// @DynamicUpdate: l'UPDATE contiene solo le colonne cambiate. Senza, ogni heartbeat riscriverebbe TUTTA la riga
// con i valori letti poco prima, cancellando una modifica fatta nello stesso istante dal sito (es. il nome).
@Data
@Entity
@DynamicUpdate
@Table(name = "stazioni")
public class Stazione {

    @Id                                                     // Indica che questo campo rappresenta la chiave primaria (Primary Key) della tabella.
    @GeneratedValue(strategy = GenerationType.IDENTITY)     // Il valore viene generato automaticamente dal database, tramite AUTO_INCREMENT.
    @Column(name = "id_stazione")                           // Specifica che il campo Java corrisponde alla colonna "id_stazione" nella tabella.
    private Long idStazione;

    @Column(name = "id_campo")
    private Long idCampo; // Può essere null finché è in attesa

    @Column(name = "id_utente", nullable = false)
    private Long idUtente;

    @Column(name = "mac", nullable = false, unique = true)
    private String mac;

    @Column(name = "token_hash", nullable = false)
    private String tokenHash;

    @Column(name = "stato_registrazione", nullable = false)
    private String statoRegistrazione = "IN_ATTESA";                        //di default è in attesa finché l'utente non la
                                                                            //conferma e la posiziona sulla mappa

    @Column(name = "nome")
    private String nome;

    @Column(name = "latitudine")
    private Double latitudine;

    @Column(name = "longitudine")
    private Double longitudine;

    @Column(name = "firmware_version")
    private String firmwareVersion;

    @Column(name = "mm_per_scatto", nullable = false)
    private BigDecimal mmPerScatto = new BigDecimal("0.2794");

    @Column(name = "intervallo_misurazione_ms", nullable = false)
    private Integer intervalloMisurazioneMs = 3600000;             //di default legge i parametri ogni ora

    @Column(name = "intervallo_heartbeat_ms", nullable = false)
    private Integer intervalloHeartbeatMs = 60000;             //serve a dire "sono vivo" ogni minuto, il valore temporale potrebbe variare

    @Column(name = "ultimo_contatto")
    private OffsetDateTime ultimoContatto;

    @Column(name = "ultimo_rssi")
    private Integer ultimoRssi;

    @Column(name = "ultimo_uptime_s")
    private Long ultimoUptimeS;

    @Column(name = "stato", nullable = false)
    private String stato = "SCONOSCIUTO";                           //di default lo stato è sconosciuto percheé non ha ancora letto
                                                                    //i parametri e capito se ci sono situazioni GIALLE,VERDI o ROSSE

    @Column(name = "causa_stato")
    private String causaStato;

    @Column(name = "lettura_forzata_richiesta", nullable = false)
    private Boolean letturaForzataRichiesta = false;
}