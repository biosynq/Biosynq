-- Misure di prova per la stazione 2 ("Oliveto di prova"), servono a provare grafici e colori.
-- Crea una misura all'ora per gli ultimi 30 giorni (720 righe) con valori realistici.
-- Si può rilanciare quando si vuole: prima cancella le misure della stazione 2 e poi le rifà
-- (l'ultima misura è sempre "adesso").
-- Solo per lo sviluppo, da non lanciare sul database delle stazioni vere!
--
-- Per usarlo: su Supabase SQL Editor, si incolla tutto e si preme Run

BEGIN;  -- tutto o niente, se una riga fallisce non cambia niente

-- 1. togliamo le misure vecchie della stazione 2 (solo quelle, le altre stazioni non le tocchiamo)
DELETE FROM misure WHERE id_stazione = 2;

-- 2. le 720 misure nuove.
-- generate_series(0, 719) fa una riga per ogni numero da 0 a 719, e h è quante ore fa.
-- le altre colonne si calcolano da h. ora_it è l'ora del giorno in Italia (da 0 a 23),
-- serve per far salire la temperatura di giorno. s sono le ore passate dall'inizio dell'ultima pioggia
-- (piove ogni 10 giorni, cioè 240 ore). I numeri li abbiamo scelti in modo che l'ultima pioggia
-- sia iniziata 14 ore fa, così anche il grafico delle 24 ore fa vedere la salita e la discesa
INSERT INTO misure (id_stazione, data_ricezione,
                    temperatura_aria, umidita_aria, temperatura_suolo, umidita_suolo,
                    ec_suolo, ph_suolo, azoto, fosforo, potassio,
                    scatti, dht_ok, npk_ok, rssi)
SELECT
    2,
    orario,
    -- facciamo finta che il sensore dell'aria sia guasto per 5 ore (da 100 a 104 ore fa): NULL, mai 0
    CASE WHEN h BETWEEN 100 AND 104 THEN NULL
         ELSE round((14 + 6 * sin(2 * pi() * (ora_it - 9) / 24) + random() * 2)::numeric, 1) END,
    CASE WHEN h BETWEEN 100 AND 104 THEN NULL
         ELSE round((70 - 15 * sin(2 * pi() * (ora_it - 9) / 24) + random() * 6)::numeric, 1) END,
    round((13 + 2 * sin(2 * pi() * (ora_it - 12) / 24) + random() * 0.5)::numeric, 1),
    umid_suolo,
    (600 + umid_suolo * 10)::int,                    -- EC: con più acqua c'è più conducibilità
    round((7 + (random() - 0.5) * 0.4)::numeric, 1), -- pH tra 6.8 e 7.2
    ((600 + umid_suolo * 10) / 20)::int,             -- l'azoto è circa EC diviso 20 (come fa la sonda vera)
    ((600 + umid_suolo * 10) / 40)::int,
    ((600 + umid_suolo * 10) / 10)::int,
    -- la pioggia: nelle prime 6 ore di ogni ciclo 3 scatti all'ora (più o meno 0,8 mm/h)
    CASE WHEN s < 6 THEN 3 ELSE 0 END,
    NOT (h BETWEEN 100 AND 104),                     -- dht_ok è false durante il guasto
    true,
    -60
FROM (
    -- la sottoquery prepara h, orario, ora_it, s e l'umidità del suolo che usiamo sopra
    SELECT h, orario, ora_it, s,
           round((CASE
                      -- mentre piove l'umidità sale di 3 punti all'ora (da 15% a 30%)
                      WHEN s < 6 THEN 15 + s * 3
                      -- dopo la pioggia scende piano: da 33% a circa 14% in 10 giorni
                      -- (gli ultimi giorni del ciclo sta sotto 15, quindi colture gialle)
                      ELSE 33 - (s - 6) * 0.08
                  END
                  + random() * 1.5)::numeric, 1) AS umid_suolo   -- più un po' di "rumore" del sensore
    FROM (
        SELECT h,
               now() - h * interval '1 hour' AS orario,
               extract(hour FROM (now() - h * interval '1 hour') AT TIME ZONE 'Europe/Rome') AS ora_it,
               (14 - h + 720) % 240 AS s    -- il + 720 serve perché il numero non venga negativo
        FROM generate_series(0, 719) AS h
    ) AS base
) AS valori;

-- 3. la stazione risulta appena sentita, quindi online (torna offline da sola dopo 3 ore)
UPDATE stazioni SET ultimo_contatto = now() WHERE id_stazione = 2;

COMMIT;

-- per controllare, deve dire 720
SELECT count(*) AS misure_create FROM misure WHERE id_stazione = 2;
