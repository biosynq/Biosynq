package com.biosynq.backend.entity;

import lombok.AllArgsConstructor; // che genera automaticamente un costruttore con tutti gli attributi della classe.
import lombok.Data;               // genera automaticamente getter, setter, toString(), equals() e hashCode().
import lombok.NoArgsConstructor;  // genera automaticamente un costruttore senza parametri.
import java.io.Serializable;      // permette agli oggetti della classe di essere serializzati (convertiti in una sequenza di byte).

@Data // Genera automaticamente getter, setter, toString(), equals() e hashCode().
@NoArgsConstructor // Genera un costruttore vuoto, senza parametri.
@AllArgsConstructor // Genera un costruttore che accetta tutti gli attributi della classe.
public class StazioneColturaId implements Serializable {

    private Long idStazione; // Identificativo della stazione: rappresenta la prima parte della chiave primaria composta.
    private Long idColtura;   // Identificativo della coltura: rappresenta la seconda parte della chiave primaria composta.
}