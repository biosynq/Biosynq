-- =====================================================================
-- BIOSYNQ - Dati iniziali
-- Da eseguire DOPO 01_tabelle.sql, nel SQL Editor di Supabase.
-- =====================================================================

-- ---------------------------------------------------------------------
-- COLTURE: le 5 colture iniziali con le loro soglie.
-- ATTENZIONE: valori PROVVISORI (ricerca del 14/11/2026), da confermare.
-- L'umidità del suolo è una stima nostra: va calibrata sul terreno reale.
-- temp_gelo = temperatura del SUOLO sotto cui c'è rischio gelo
-- (si usa la sonda e non il DHT11, che sotto 0 °C non è affidabile).
-- Il suolo di notte è più caldo dell'aria: per questo temp_gelo è
-- 2 °C più alta della temperatura a cui la pianta subisce danni.
-- id_coltura non si scrive: lo genera il database (IDENTITY).
-- ---------------------------------------------------------------------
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

-- Controllo: deve restituire 5 righe
-- SELECT * FROM colture ORDER BY id_coltura;

-- ---------------------------------------------------------------------
-- PIANI: Free e Pro (decisi il 15/12/2026).
-- max_analisi_ai = consigli AI manuali al giorno, per stazione.
-- max_letture_forzate = quante volte al giorno si può usare "Misura ora" su ogni stazione.
-- max_campi 999 = in pratica illimitati.
-- costo = solo informativo, nessun pagamento vero.
-- durata_mesi NULL = il piano non scade.
-- ---------------------------------------------------------------------
BEGIN;

INSERT INTO piani
    (nome, durata_mesi, max_analisi_ai, max_letture_forzate,
     max_stazioni, max_campi, costo, giorni_storico)
VALUES
    ('Free', NULL, 1, 5,  1,   1, 0.00,  7),
    ('Pro',  NULL, 3, 5, 10, 999, 9.90, 30);

COMMIT;

-- Controllo: deve restituire 2 righe
-- SELECT * FROM piani ORDER BY id_piano;
