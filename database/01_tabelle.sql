-- =====================================================================
-- BIOSYNQ - Creazione delle tabelle del database (PostgreSQL su Supabase)
-- Schema deciso il 17/11/2026 (vedi docs/02, sezione D5-quater)
--
-- Come si usa: Supabase -> SQL Editor -> New query -> incolla tutto -> Run
-- BEGIN ... COMMIT: o viene creato TUTTO, o (se c'è un errore) NIENTE.
-- =====================================================================

BEGIN;

-- ---------------------------------------------------------------------
-- 1) PIANI: i piani Base / Plus / Pro con i loro limiti
--    (va creata per prima perché ABBONAMENTI la usa)
-- ---------------------------------------------------------------------
CREATE TABLE piani (
    id_piano             BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY, -- numero automatico
    nome                 TEXT    NOT NULL UNIQUE,              -- es. 'Plus mensile'
    durata_mesi          INTEGER CHECK (durata_mesi > 0),      -- NULL = senza scadenza (Base)
    max_analisi_ai       INTEGER NOT NULL CHECK (max_analisi_ai >= 0),      -- al giorno, per stazione
    max_letture_forzate  INTEGER NOT NULL CHECK (max_letture_forzate >= 0), -- al giorno, per stazione
    max_stazioni         INTEGER NOT NULL CHECK (max_stazioni > 0),
    max_campi            INTEGER NOT NULL CHECK (max_campi > 0),
    costo                NUMERIC(8,2) NOT NULL DEFAULT 0 CHECK (costo >= 0), -- solo informativo
    giorni_storico       INTEGER NOT NULL CHECK (giorni_storico >= 7)       -- almeno 7 per il grafico a 7 giorni (Free = 7, Pro = 30)
);

-- ---------------------------------------------------------------------
-- 2) UTENTI
-- ---------------------------------------------------------------------
CREATE TABLE utenti (
    id_utente               BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    nome_utente             TEXT NOT NULL,
    email                   TEXT NOT NULL UNIQUE,
    password_hash           TEXT NOT NULL,                     -- password cifrata (BCrypt), mai in chiaro
    -- per ora l'unico ruolo ammesso è AGRICOLTORE (admin/installatore = sviluppo futuro)
    ruolo                   TEXT NOT NULL DEFAULT 'AGRICOLTORE' CHECK (ruolo IN ('AGRICOLTORE')),
    data_creazione          TIMESTAMPTZ NOT NULL DEFAULT now(), -- data e ora con fuso orario
    -- chiave da scrivere nel portale della stazione; 16-128 caratteri come chiede il firmware
    chiave_utente_stazioni  TEXT NOT NULL UNIQUE
                            CHECK (length(chiave_utente_stazioni) BETWEEN 16 AND 128),
    -- false = registrato ma non ha ancora cliccato il link dell'email: il login è bloccato.
    -- DEFAULT true: gli utenti creati prima delle email (18/12/2026) restano confermati;
    -- è la registrazione (backend) a mettere false agli utenti nuovi.
    confermato              BOOLEAN NOT NULL DEFAULT true
);

-- ---------------------------------------------------------------------
-- 3) ABBONAMENTI: quale piano ha (o ha avuto) ogni utente
-- ---------------------------------------------------------------------
CREATE TABLE abbonamenti (
    id_abbonamento       BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    id_piano             BIGINT NOT NULL REFERENCES piani (id_piano),
    -- ON DELETE CASCADE: se si cancella l'utente, si cancellano anche i suoi abbonamenti
    id_utente            BIGINT NOT NULL REFERENCES utenti (id_utente) ON DELETE CASCADE,
    data_sottoscrizione  TIMESTAMPTZ NOT NULL DEFAULT now(),
    data_scadenza        TIMESTAMPTZ,                          -- NULL = nessuna scadenza
    stato                TEXT NOT NULL DEFAULT 'ATTIVO'
                         CHECK (stato IN ('ATTIVO', 'SCADUTO', 'ANNULLATO')),
    CHECK (data_scadenza IS NULL OR data_scadenza > data_sottoscrizione)
);

-- Un solo abbonamento ATTIVO per utente.
-- Un CHECK guarda una riga alla volta, quindi non basta: serve un indice
-- "unico, ma solo tra le righe con stato ATTIVO" (indice unico parziale).
CREATE UNIQUE INDEX un_abbonamento_attivo_per_utente
    ON abbonamenti (id_utente) WHERE stato = 'ATTIVO';

-- ---------------------------------------------------------------------
-- 3-bis) CODICI_EMAIL: i link mandati per email (aggiunta il 18/12/2026)
--    Una riga per ogni link: conferma della registrazione o password dimenticata.
--    Tabella e non colonna di utenti: con "Rimanda l'email" ogni link ha la sua riga e la sua scadenza.
-- ---------------------------------------------------------------------
CREATE TABLE codici_email (
    id_codice       BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    id_utente       BIGINT NOT NULL REFERENCES utenti (id_utente) ON DELETE CASCADE,
    codice          TEXT NOT NULL UNIQUE,                      -- impronta SHA-256 della parte segreta del link (come token_hash)
    tipo            TEXT NOT NULL CHECK (tipo IN ('CONFERMA', 'PASSWORD')),
    scadenza        TIMESTAMPTZ NOT NULL,                      -- dopo questa ora il link non vale più
    usato           BOOLEAN NOT NULL DEFAULT false,            -- un link vale una volta sola
    data_creazione  TIMESTAMPTZ NOT NULL DEFAULT now()
);

-- ---------------------------------------------------------------------
-- 4) CAMPI: gli appezzamenti di un utente
-- ---------------------------------------------------------------------
CREATE TABLE campi (
    id_campo        BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    id_utente       BIGINT NOT NULL REFERENCES utenti (id_utente) ON DELETE CASCADE,
    nome_campo      TEXT NOT NULL,
    perimetro       JSONB,                                     -- contorno in GeoJSON, può mancare
    superficie      NUMERIC(10,4) CHECK (superficie > 0),      -- ettari, può mancare
    data_creazione  TIMESTAMPTZ NOT NULL DEFAULT now()
);

-- ---------------------------------------------------------------------
-- 5) STAZIONI
-- ---------------------------------------------------------------------
CREATE TABLE stazioni (
    id_stazione                BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY, -- è l'id mandato all'ESP32
    -- vuoto finché la stazione è IN_ATTESA; senza ON DELETE: un campo con stazioni
    -- non si può cancellare finché le stazioni non vengono spostate
    id_campo                   BIGINT REFERENCES campi (id_campo),
    id_utente                  BIGINT NOT NULL REFERENCES utenti (id_utente) ON DELETE CASCADE,
    -- MAC in maiuscolo, formato XX:XX:XX:XX:XX:XX (controllato con un'espressione regolare)
    mac                        TEXT NOT NULL UNIQUE
                               CHECK (mac ~ '^([0-9A-F]{2}:){5}[0-9A-F]{2}$'),
    token_hash                 TEXT NOT NULL,                  -- token cifrato, mai in chiaro
    stato_registrazione        TEXT NOT NULL DEFAULT 'IN_ATTESA'
                               CHECK (stato_registrazione IN ('IN_ATTESA', 'ATTIVA', 'DISATTIVA')),
    nome                       TEXT,                           -- lo sceglie l'utente dopo
    latitudine                 DOUBLE PRECISION CHECK (latitudine  BETWEEN -90  AND 90),
    longitudine                DOUBLE PRECISION CHECK (longitudine BETWEEN -180 AND 180),
    firmware_version           TEXT,
    mm_per_scatto              NUMERIC(6,4) NOT NULL DEFAULT 0.2794
                               CHECK (mm_per_scatto BETWEEN 0.01 AND 5),
    -- limiti del firmware di Gabri; valori di default proposti (1 ora e 1 minuto), da confermare
    intervallo_misurazione_ms  INTEGER NOT NULL DEFAULT 3600000
                               CHECK (intervallo_misurazione_ms BETWEEN 5000 AND 86400000),
    intervallo_heartbeat_ms    INTEGER NOT NULL DEFAULT 60000
                               CHECK (intervallo_heartbeat_ms BETWEEN 5000 AND 3600000),
    ultimo_contatto            TIMESTAMPTZ,                    -- serve per capire se è offline
    ultimo_rssi                INTEGER,                        -- segnale Wi-Fi in dBm
    ultimo_uptime_s            BIGINT,                         -- se riparte da 0 = riavvio
    stato                      TEXT NOT NULL DEFAULT 'SCONOSCIUTO'
                               CHECK (stato IN ('VERDE', 'GIALLO', 'ROSSO', 'SCONOSCIUTO')),
    causa_stato                TEXT,                           -- vuoto se VERDE
    lettura_forzata_richiesta  BOOLEAN NOT NULL DEFAULT false,
    -- una stazione ATTIVA deve avere un campo
    CHECK (stato_registrazione <> 'ATTIVA' OR id_campo IS NOT NULL)
    -- NB: che il campo sia dello stesso utente della stazione lo controlla il backend
);

-- ---------------------------------------------------------------------
-- 6) MISURE: una riga per ogni pacchetto "dati" della stazione
--    Nessun CHECK sui valori: se un valore è impossibile il backend lo salva
--    come NULL (BE-2) invece di far rifiutare tutta la riga.
-- ---------------------------------------------------------------------
CREATE TABLE misure (
    id_misura          BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    id_stazione        BIGINT NOT NULL REFERENCES stazioni (id_stazione) ON DELETE CASCADE,
    data_ricezione     TIMESTAMPTZ NOT NULL DEFAULT now(),     -- ora del SERVER
    temperatura_aria   DOUBLE PRECISION,                       -- °C   (NULL = DHT11 guasto)
    umidita_aria       DOUBLE PRECISION,                       -- %
    temperatura_suolo  DOUBLE PRECISION,                       -- °C, anche negativa
    umidita_suolo      DOUBLE PRECISION,                       -- %
    ec_suolo           INTEGER,                                -- µS/cm
    ph_suolo           DOUBLE PRECISION,                       -- NULL = sonda guasta o pH non affidabile
    azoto              INTEGER,                                -- mg/kg, INDICATIVO
    fosforo            INTEGER,                                -- mg/kg, INDICATIVO
    potassio           INTEGER,                                -- mg/kg, INDICATIVO
    scatti             INTEGER NOT NULL DEFAULT 0 CHECK (scatti >= 0), -- dall'invio precedente
    dht_ok             BOOLEAN NOT NULL,
    npk_ok             BOOLEAN NOT NULL,
    rssi               INTEGER,
    uptime_s           BIGINT,
    forzata            BOOLEAN NOT NULL DEFAULT false          -- true = "Misura ora" dell'utente
);

-- Indice: come l'indice di un libro, fa trovare subito le misure di una stazione
-- in ordine di data (serve ai grafici, che leggono sempre così).
CREATE INDEX idx_misure_stazione_data ON misure (id_stazione, data_ricezione DESC);

-- ---------------------------------------------------------------------
-- 7) SUGGERIMENTI: i consigli dell'AI
-- ---------------------------------------------------------------------
CREATE TABLE suggerimenti (
    id_suggerimento    BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    id_stazione        BIGINT NOT NULL REFERENCES stazioni (id_stazione) ON DELETE CASCADE,
    tipo_analisi       TEXT NOT NULL CHECK (tipo_analisi IN ('AUTOMATICA', 'MANUALE')),
    urgenza            TEXT NOT NULL CHECK (urgenza IN ('INFO', 'ATTENZIONE', 'PERICOLO')),
    titolo             TEXT NOT NULL,
    testo              TEXT NOT NULL,
    parametri_passati  JSONB NOT NULL,                         -- i dati su cui si basa il consiglio
    letta              BOOLEAN NOT NULL DEFAULT false,
    data_creazione     TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX idx_suggerimenti_stazione_data ON suggerimenti (id_stazione, data_creazione DESC);

-- ---------------------------------------------------------------------
-- 8) COLTURE: solo il tipo di pianta con le soglie (niente NPK)
-- ---------------------------------------------------------------------
CREATE TABLE colture (
    id_coltura      BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    nome_coltura    TEXT NOT NULL UNIQUE,
    umid_suolo_min  DOUBLE PRECISION NOT NULL,                 -- %
    umid_suolo_max  DOUBLE PRECISION NOT NULL,
    ph_min          DOUBLE PRECISION NOT NULL,
    ph_max          DOUBLE PRECISION NOT NULL,
    temp_aria_min   DOUBLE PRECISION NOT NULL,                 -- °C
    temp_aria_max   DOUBLE PRECISION NOT NULL,
    temp_gelo       DOUBLE PRECISION NOT NULL,                 -- °C del SUOLO: sotto c'è rischio gelo
    CHECK (umid_suolo_min < umid_suolo_max),
    CHECK (ph_min < ph_max),
    CHECK (temp_aria_min < temp_aria_max)
);

-- ---------------------------------------------------------------------
-- 9) STAZIONI_COLTURE: quali colture ci sono vicino a ogni stazione (N:M)
-- ---------------------------------------------------------------------
CREATE TABLE stazioni_colture (
    id_stazione  BIGINT NOT NULL REFERENCES stazioni (id_stazione) ON DELETE CASCADE,
    -- senza ON DELETE: una coltura usata da qualche stazione non si può cancellare
    id_coltura   BIGINT NOT NULL REFERENCES colture (id_coltura),
    PRIMARY KEY (id_stazione, id_coltura)                      -- la coppia non si ripete
);

-- ---------------------------------------------------------------------
-- RLS attiva su tutte le tabelle, SENZA regole: chiude l'accesso diretto
-- dall'API pubblica di Supabase. Il backend Java entra come amministratore
-- e non viene bloccato. (vedi docs/02, D10)
-- ---------------------------------------------------------------------
ALTER TABLE piani            ENABLE ROW LEVEL SECURITY;
ALTER TABLE utenti           ENABLE ROW LEVEL SECURITY;
ALTER TABLE abbonamenti      ENABLE ROW LEVEL SECURITY;
ALTER TABLE campi            ENABLE ROW LEVEL SECURITY;
ALTER TABLE stazioni         ENABLE ROW LEVEL SECURITY;
ALTER TABLE misure           ENABLE ROW LEVEL SECURITY;
ALTER TABLE suggerimenti     ENABLE ROW LEVEL SECURITY;
ALTER TABLE colture          ENABLE ROW LEVEL SECURITY;
ALTER TABLE stazioni_colture ENABLE ROW LEVEL SECURITY;
ALTER TABLE codici_email     ENABLE ROW LEVEL SECURITY;    -- aggiunta il 20/12/2026: senza, con la chiave anon si potevano leggere/scrivere i codici di reset

COMMIT;
