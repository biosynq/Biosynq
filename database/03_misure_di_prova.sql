-- MISURE DI PROVA per la stazione 2 ("Oliveto di prova"), per provare grafici e colori.
-- Crea UNA misura all'ora per gli ultimi 30 giorni (720 righe), con valori realistici.
-- Si può rilanciare quando si vuole: prima cancella le misure della stazione 2, poi le ricrea
-- (l'ultima misura è sempre "adesso").
-- ⚠️ Solo per lo sviluppo: NON eseguirlo sul database delle stazioni vere.
--
-- Come si usa: Supabase → SQL Editor → incolla tutto → Run.

BEGIN;  -- tutto o niente: se una riga fallisce, non cambia nulla

-- 1. Via le misure vecchie della stazione 2 (solo quelle: le altre stazioni non si toccano)
DELETE FROM misure WHERE id_stazione = 2;

-- 2. Le 720 misure nuove.
-- generate_series(0, 719) = "una riga per ogni numero da 0 a 719": h = quante ore fa.
-- Le altre colonne si calcolano da h:
--   ora_it = l'ora del giorno in Italia (0–23), per far salire la temperatura di giorno
--   s      = ore passate dall'inizio dell'ultima pioggia (piove ogni 10 giorni = 240 ore).
--            I numeri sono scelti in modo che l'ultima pioggia sia iniziata 14 ore fa:
--            così anche il grafico delle ultime 24 ore mostra la salita e la discesa.
INSERT INTO misure (id_stazione, data_ricezione,
                    temperatura_aria, umidita_aria, temperatura_suolo, umidita_suolo,
                    ec_suolo, ph_suolo, azoto, fosforo, potassio,
                    scatti, dht_ok, npk_ok, rssi)
SELECT
    2,
    orario,
    -- Sensore dell'aria "guasto" per 5 ore (da 100 a 104 ore fa) → NULL, mai 0
    CASE WHEN h BETWEEN 100 AND 104 THEN NULL
         ELSE round((14 + 6 * sin(2 * pi() * (ora_it - 9) / 24) + random() * 2)::numeric, 1) END,
    CASE WHEN h BETWEEN 100 AND 104 THEN NULL
         ELSE round((70 - 15 * sin(2 * pi() * (ora_it - 9) / 24) + random() * 6)::numeric, 1) END,
    round((13 + 2 * sin(2 * pi() * (ora_it - 12) / 24) + random() * 0.5)::numeric, 1),
    umid_suolo,
    (600 + umid_suolo * 10)::int,                    -- EC: più acqua → più conducibilità
    round((7 + (random() - 0.5) * 0.4)::numeric, 1), -- pH tra 6.8 e 7.2
    ((600 + umid_suolo * 10) / 20)::int,             -- azoto ≈ EC ÷ 20 (come la sonda vera)
    ((600 + umid_suolo * 10) / 40)::int,
    ((600 + umid_suolo * 10) / 10)::int,
    -- Pioggia: nelle prime 6 ore di ogni ciclo, 3 scatti all'ora (≈ 0,8 mm/h)
    CASE WHEN s < 6 THEN 3 ELSE 0 END,
    NOT (h BETWEEN 100 AND 104),                     -- dht_ok = false durante il guasto
    true,
    -60
FROM (
    -- Sottoquery: prepara h, orario, ora_it, s e l'umidità del suolo, usati sopra
    SELECT h, orario, ora_it, s,
           round((CASE
                      -- durante la pioggia l'umidità sale di 3 punti all'ora (15% → 30%)
                      WHEN s < 6 THEN 15 + s * 3
                      -- dopo la pioggia scende piano: da 33% a circa 14% in 10 giorni
                      -- (gli ultimi giorni del ciclo sono sotto 15 → colture gialle)
                      ELSE 33 - (s - 6) * 0.08
                  END
                  + random() * 1.5)::numeric, 1) AS umid_suolo   -- + un po' di "rumore" del sensore
    FROM (
        SELECT h,
               now() - h * interval '1 hour' AS orario,
               extract(hour FROM (now() - h * interval '1 hour') AT TIME ZONE 'Europe/Rome') AS ora_it,
               (14 - h + 720) % 240 AS s    -- + 720 perché il numero non diventi negativo
        FROM generate_series(0, 719) AS h
    ) AS base
) AS valori;

-- 3. La stazione risulta "appena sentita" → online (tornerà offline da sola dopo 3 ore)
UPDATE stazioni SET ultimo_contatto = now() WHERE id_stazione = 2;

COMMIT;

-- Controllo: deve dire 720
SELECT count(*) AS misure_create FROM misure WHERE id_stazione = 2;
