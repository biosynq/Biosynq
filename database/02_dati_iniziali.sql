-- BIOSYNQ, i dati iniziali.
-- Va lanciato dopo 01_tabelle.sql, nel SQL Editor di Supabase

-- Le colture: le 5 iniziali con le loro soglie.
-- occhio che sono valori provvisori, presi dalla nostra ricerca e ancora da confermare.
-- l'umidità del suolo è una stima nostra e andrebbe tarata sul terreno vero.
-- temp_gelo è la temperatura del suolo sotto la quale c'è rischio gelo
-- (usiamo la sonda e non il DHT11, che sotto 0 °C non è affidabile).
-- di notte il suolo è più caldo dell'aria, per questo temp_gelo è 2 °C più alta
-- della temperatura a cui la pianta si rovina.
-- id_coltura non lo scriviamo perché lo crea il database (IDENTITY)
BEGIN;

INSERT INTO colture
    (nome_coltura, umid_suolo_min, umid_suolo_max, ph_min, ph_max,
     temp_aria_min, temp_aria_max, temp_gelo)
VALUES
    ('Olivo',    15, 35, 6.0, 8.0,  5, 35,  2),  -- teme il ristagno
    ('Mandorlo', 15, 35, 6.0, 8.0,  5, 35,  4),  -- in fioritura danni già a -2 °C
    ('Ciliegio', 20, 35, 6.0, 7.5,  5, 30,  4),  -- sensibile a gelo e ristagno
    ('Vite',     15, 35, 6.0, 8.0,  5, 35,  2),  -- cresce bene con pH tra 6 e 8
    ('Basilico', 25, 40, 6.0, 7.5, 15, 30, 10);  -- danni da freddo sotto 10-12 °C

COMMIT;

-- per controllare, deve dare 5 righe
-- SELECT * FROM colture ORDER BY id_coltura;

-- I piani, Free e Pro.
-- max_analisi_ai sono i consigli AI chiesti a mano al giorno, per ogni stazione.
-- max_letture_forzate è quante volte al giorno si può usare "Misura ora" su ogni stazione.
-- max_campi a 999 vuol dire praticamente senza limite.
-- costo è solo per informazione, non si paga niente davvero.
-- durata_mesi NULL vuol dire che il piano non scade
BEGIN;

INSERT INTO piani
    (nome, durata_mesi, max_analisi_ai, max_letture_forzate,
     max_stazioni, max_campi, costo, giorni_storico)
VALUES
    ('Free', NULL, 1, 5,  1,   1, 0.00,  7),
    ('Pro',  NULL, 3, 5, 10, 999, 9.90, 30);

COMMIT;

-- per controllare, deve dare 2 righe
-- SELECT * FROM piani ORDER BY id_piano;
