-- BIOSYNQ, creazione delle tabelle del database (PostgreSQL su Supabase)
--
-- Per usarlo: su Supabase si apre SQL Editor, New query, si incolla tutto e si preme Run.
-- BEGIN e COMMIT fanno "tutto o niente": o si creano tutte le tabelle o, se c'è un errore, nessuna

BEGIN;

-- 1) piani: i piani (Free e Pro) con i loro limiti.
-- va creata per prima perché la usa abbonamenti
CREATE TABLE piani (
    id_piano             BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY, -- numero che dà il database da solo
    nome                 TEXT    NOT NULL UNIQUE,              -- tipo 'Free' o 'Pro'
    durata_mesi          INTEGER CHECK (durata_mesi > 0),      -- NULL se non scade (il Free)
    max_analisi_ai       INTEGER NOT NULL CHECK (max_analisi_ai >= 0),      -- al giorno, per stazione
    max_letture_forzate  INTEGER NOT NULL CHECK (max_letture_forzate >= 0), -- al giorno, per stazione
    max_stazioni         INTEGER NOT NULL CHECK (max_stazioni > 0),
    max_campi            INTEGER NOT NULL CHECK (max_campi > 0),
    costo                NUMERIC(8,2) NOT NULL DEFAULT 0 CHECK (costo >= 0), -- solo per informazione
    giorni_storico       INTEGER NOT NULL CHECK (giorni_storico >= 7)       -- almeno 7 per il grafico a 7 giorni (il Free ha 7, il Pro 30)
);

-- 2) utenti
CREATE TABLE utenti (
    id_utente               BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    nome_utente             TEXT NOT NULL,
    email                   TEXT NOT NULL UNIQUE,
    password_hash           TEXT NOT NULL,                     -- l'hash della password fatto con BCrypt, mai la password vera
    -- per ora l'unico ruolo è AGRICOLTORE (admin e installatore sono sviluppi futuri)
    ruolo                   TEXT NOT NULL DEFAULT 'AGRICOLTORE' CHECK (ruolo IN ('AGRICOLTORE')),
    data_creazione          TIMESTAMPTZ NOT NULL DEFAULT now(), -- data e ora con fuso orario
    -- la chiave da scrivere nel portale della stazione, tra 16 e 128 caratteri come vuole il firmware
    chiave_utente_stazioni  TEXT NOT NULL UNIQUE
                            CHECK (length(chiave_utente_stazioni) BETWEEN 16 AND 128),
    -- false se si è registrato ma non ha ancora cliccato il link dell'email, e allora non può fare login.
    -- il default è true così gli utenti creati prima che ci fossero le email restano confermati,
    -- mentre agli utenti nuovi false lo mette la registrazione nel backend
    confermato              BOOLEAN NOT NULL DEFAULT true
);

-- 3) abbonamenti: che piano ha (o ha avuto) ogni utente
CREATE TABLE abbonamenti (
    id_abbonamento       BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    id_piano             BIGINT NOT NULL REFERENCES piani (id_piano),
    -- con ON DELETE CASCADE se si cancella l'utente si cancellano anche i suoi abbonamenti
    id_utente            BIGINT NOT NULL REFERENCES utenti (id_utente) ON DELETE CASCADE,
    data_sottoscrizione  TIMESTAMPTZ NOT NULL DEFAULT now(),
    data_scadenza        TIMESTAMPTZ,                          -- NULL se non scade
    stato                TEXT NOT NULL DEFAULT 'ATTIVO'
                         CHECK (stato IN ('ATTIVO', 'SCADUTO', 'ANNULLATO')),
    CHECK (data_scadenza IS NULL OR data_scadenza > data_sottoscrizione)
);

-- ogni utente può avere un solo abbonamento ATTIVO.
-- un CHECK guarda una riga alla volta e qui non basta, serve un indice
-- "unico, ma solo tra le righe con stato ATTIVO" (si chiama indice unico parziale)
CREATE UNIQUE INDEX un_abbonamento_attivo_per_utente
    ON abbonamenti (id_utente) WHERE stato = 'ATTIVO';

-- 3-bis) codici_email: i link che mandiamo per email.
-- una riga per ogni link, per la conferma della registrazione o per la password dimenticata.
-- l'abbiamo fatta come tabella e non come colonna di utenti perché con "Rimanda l'email"
-- ogni link deve avere la sua riga e la sua scadenza
CREATE TABLE codici_email (
    id_codice       BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    id_utente       BIGINT NOT NULL REFERENCES utenti (id_utente) ON DELETE CASCADE,
    codice          TEXT NOT NULL UNIQUE,                      -- l'impronta SHA-256 del codice del link (come token_hash)
    tipo            TEXT NOT NULL CHECK (tipo IN ('CONFERMA', 'PASSWORD')),
    scadenza        TIMESTAMPTZ NOT NULL,                      -- dopo quest'ora il link non vale più
    usato           BOOLEAN NOT NULL DEFAULT false,            -- un link si usa una volta sola
    data_creazione  TIMESTAMPTZ NOT NULL DEFAULT now()
);

-- 4) campi: i pezzi di terra di un utente
CREATE TABLE campi (
    id_campo        BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    id_utente       BIGINT NOT NULL REFERENCES utenti (id_utente) ON DELETE CASCADE,
    nome_campo      TEXT NOT NULL,
    perimetro       JSONB,                                     -- il contorno in GeoJSON, può non esserci
    superficie      NUMERIC(10,4) CHECK (superficie > 0),      -- in ettari, può non esserci
    data_creazione  TIMESTAMPTZ NOT NULL DEFAULT now()
);

-- 5) stazioni
CREATE TABLE stazioni (
    id_stazione                BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY, -- è l'id che mandiamo all'ESP32
    -- resta vuoto finché la stazione è IN_ATTESA. non c'è ON DELETE, quindi un campo
    -- con dentro delle stazioni non si può cancellare finché non le sposti
    id_campo                   BIGINT REFERENCES campi (id_campo),
    id_utente                  BIGINT NOT NULL REFERENCES utenti (id_utente) ON DELETE CASCADE,
    -- il MAC in maiuscolo nel formato XX:XX:XX:XX:XX:XX (lo controlla un'espressione regolare)
    mac                        TEXT NOT NULL UNIQUE
                               CHECK (mac ~ '^([0-9A-F]{2}:){5}[0-9A-F]{2}$'),
    token_hash                 TEXT NOT NULL,                  -- l'impronta del token, mai il token vero
    stato_registrazione        TEXT NOT NULL DEFAULT 'IN_ATTESA'
                               CHECK (stato_registrazione IN ('IN_ATTESA', 'ATTIVA', 'DISATTIVA')),
    nome                       TEXT,                           -- lo sceglie l'utente dopo
    latitudine                 DOUBLE PRECISION CHECK (latitudine  BETWEEN -90  AND 90),
    longitudine                DOUBLE PRECISION CHECK (longitudine BETWEEN -180 AND 180),
    firmware_version           TEXT,
    mm_per_scatto              NUMERIC(6,4) NOT NULL DEFAULT 0.2794
                               CHECK (mm_per_scatto BETWEEN 0.01 AND 5),
    -- i limiti del firmware di Gabri, di default 1 ora per le misure e 1 minuto per l'heartbeat
    intervallo_misurazione_ms  INTEGER NOT NULL DEFAULT 3600000
                               CHECK (intervallo_misurazione_ms BETWEEN 5000 AND 86400000),
    intervallo_heartbeat_ms    INTEGER NOT NULL DEFAULT 60000
                               CHECK (intervallo_heartbeat_ms BETWEEN 5000 AND 3600000),
    ultimo_contatto            TIMESTAMPTZ,                    -- ci serve per capire se è offline
    ultimo_rssi                INTEGER,                        -- segnale Wi-Fi in dBm
    ultimo_uptime_s            BIGINT,                         -- se riparte da 0 vuol dire che si è riavviata
    stato                      TEXT NOT NULL DEFAULT 'SCONOSCIUTO'
                               CHECK (stato IN ('VERDE', 'GIALLO', 'ROSSO', 'SCONOSCIUTO')),
    causa_stato                TEXT,                           -- vuoto se VERDE
    lettura_forzata_richiesta  BOOLEAN NOT NULL DEFAULT false,
    -- una stazione ATTIVA deve per forza avere un campo
    CHECK (stato_registrazione <> 'ATTIVA' OR id_campo IS NOT NULL)
    -- che il campo sia dello stesso utente della stazione invece lo controlla il backend
);

-- 6) misure: una riga per ogni pacchetto di dati che manda la stazione.
-- sui valori non ci sono CHECK: se un valore è impossibile il backend lo salva come NULL (BE-2)
-- invece di far rifiutare tutta la riga
CREATE TABLE misure (
    id_misura          BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    id_stazione        BIGINT NOT NULL REFERENCES stazioni (id_stazione) ON DELETE CASCADE,
    data_ricezione     TIMESTAMPTZ NOT NULL DEFAULT now(),     -- l'ora del server, non quella della stazione
    temperatura_aria   DOUBLE PRECISION,                       -- °C, NULL se il DHT11 è guasto
    umidita_aria       DOUBLE PRECISION,                       -- %
    temperatura_suolo  DOUBLE PRECISION,                       -- °C, anche negativa
    umidita_suolo      DOUBLE PRECISION,                       -- %
    ec_suolo           INTEGER,                                -- µS/cm
    ph_suolo           DOUBLE PRECISION,                       -- NULL se la sonda è guasta o il pH non è affidabile
    azoto              INTEGER,                                -- mg/kg, è solo indicativo
    fosforo            INTEGER,                                -- mg/kg, indicativo anche questo
    potassio           INTEGER,                                -- mg/kg, indicativo
    scatti             INTEGER NOT NULL DEFAULT 0 CHECK (scatti >= 0), -- dall'invio di prima
    dht_ok             BOOLEAN NOT NULL,
    npk_ok             BOOLEAN NOT NULL,
    rssi               INTEGER,
    uptime_s           BIGINT,
    forzata            BOOLEAN NOT NULL DEFAULT false          -- true se è una lettura chiesta con "Misura ora"
);

-- l'indice funziona come quello di un libro: fa trovare subito le misure di una stazione
-- in ordine di data, che è proprio come le leggono i grafici
CREATE INDEX idx_misure_stazione_data ON misure (id_stazione, data_ricezione DESC);

-- 7) suggerimenti: i consigli dell'AI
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

-- 8) colture: solo il tipo di pianta con le sue soglie (niente NPK)
CREATE TABLE colture (
    id_coltura      BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    nome_coltura    TEXT NOT NULL UNIQUE,
    umid_suolo_min  DOUBLE PRECISION NOT NULL,                 -- %
    umid_suolo_max  DOUBLE PRECISION NOT NULL,
    ph_min          DOUBLE PRECISION NOT NULL,
    ph_max          DOUBLE PRECISION NOT NULL,
    temp_aria_min   DOUBLE PRECISION NOT NULL,                 -- °C
    temp_aria_max   DOUBLE PRECISION NOT NULL,
    temp_gelo       DOUBLE PRECISION NOT NULL,                 -- °C del suolo, sotto questa c'è rischio gelo
    CHECK (umid_suolo_min < umid_suolo_max),
    CHECK (ph_min < ph_max),
    CHECK (temp_aria_min < temp_aria_max)
);

-- 9) stazioni_colture: quali colture ci sono vicino a ogni stazione (relazione N:M)
CREATE TABLE stazioni_colture (
    id_stazione  BIGINT NOT NULL REFERENCES stazioni (id_stazione) ON DELETE CASCADE,
    -- non c'è ON DELETE, quindi una coltura usata da qualche stazione non si può cancellare
    id_coltura   BIGINT NOT NULL REFERENCES colture (id_coltura),
    PRIMARY KEY (id_stazione, id_coltura)                      -- la stessa coppia non può ripetersi
);

-- RLS accesa su tutte le tabelle ma senza regole: così chiudiamo l'accesso diretto dall'API pubblica
-- di Supabase. Il backend Java entra come amministratore e non viene bloccato
ALTER TABLE piani            ENABLE ROW LEVEL SECURITY;
ALTER TABLE utenti           ENABLE ROW LEVEL SECURITY;
ALTER TABLE abbonamenti      ENABLE ROW LEVEL SECURITY;
ALTER TABLE campi            ENABLE ROW LEVEL SECURITY;
ALTER TABLE stazioni         ENABLE ROW LEVEL SECURITY;
ALTER TABLE misure           ENABLE ROW LEVEL SECURITY;
ALTER TABLE suggerimenti     ENABLE ROW LEVEL SECURITY;
ALTER TABLE colture          ENABLE ROW LEVEL SECURITY;
ALTER TABLE stazioni_colture ENABLE ROW LEVEL SECURITY;
ALTER TABLE codici_email     ENABLE ROW LEVEL SECURITY;    -- senza questa, con la chiave anon si potevano leggere e scrivere i codici delle email

COMMIT;
