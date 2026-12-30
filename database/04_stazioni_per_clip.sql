-- Stazioni finte per registrare le clip del sito (i dati sono inventati ma realistici).
-- La stazione olivo è verde, tutto nei valori ideali. La vite è gialla, col pH del suolo un po' alto
-- (terreno calcareo). Il ciliegio è rosso, per il ristagno d'acqua dopo la pioggia di ieri.
-- Per ognuna 720 misure (una all'ora per 30 giorni) e 2 consigli dell'assistente.
--
-- Per usarlo: su Supabase SQL Editor, si incolla tutto e si preme Run.
-- Si può rilanciare, cancella solo queste 3 stazioni (le riconosce dal MAC finto) e le rifà.
-- Le stazioni restano Online per circa 2 ore, quindi conviene lanciarlo poco prima di registrare

DO $$
DECLARE
    v_email  TEXT := 'gabbobarberio@gmail.com';   -- l'account su cui creare le stazioni
    v_utente BIGINT;
    v_campo  BIGINT;
BEGIN
    -- 1. l'utente: se l'email non esiste ci fermiamo e non cambia niente
    SELECT id_utente INTO v_utente FROM utenti WHERE email = lower(v_email);
    IF v_utente IS NULL THEN
        RAISE EXCEPTION 'Nessun utente con email %', v_email;
    END IF;

    -- 2. togliamo le stazioni finte vecchie (misure, colture e consigli spariscono a cascata)
    DELETE FROM stazioni
    WHERE id_utente = v_utente
      AND mac IN ('02:B1:05:C1:1B:01', '02:B1:05:C1:1B:02', '02:B1:05:C1:1B:03');

    -- 3. il campo: se c'è già lo riusiamo, così resta il perimetro se era stato disegnato dal sito
    SELECT id_campo INTO v_campo FROM campi
    WHERE id_utente = v_utente AND nome_campo = 'Podere Murgia'
    ORDER BY id_campo LIMIT 1;
    IF v_campo IS NULL THEN
        INSERT INTO campi (id_utente, nome_campo) VALUES (v_utente, 'Podere Murgia')
        RETURNING id_campo INTO v_campo;
    END IF;

    -- 4. le 3 stazioni. Il token è finto, quindi nessun ESP32 può collegarsi al posto loro.
    --    heartbeat di 1 ora (il massimo), così la targhetta resta Online per circa 2 ore
    INSERT INTO stazioni (id_campo, id_utente, mac, token_hash, stato_registrazione, nome,
                          latitudine, longitudine, firmware_version, intervallo_heartbeat_ms,
                          ultimo_contatto, ultimo_rssi, ultimo_uptime_s)
    SELECT v_campo, v_utente, d.mac, 'stazione-dimostrativa', 'ATTIVA', d.nome,
           d.lat, d.lon, '1.0.0', 3600000, now(), d.rssi, 2592000
    FROM (VALUES
        ('02:B1:05:C1:1B:01', 'Stazione olivo',    40.9052, 17.0318, -54),
        ('02:B1:05:C1:1B:02', 'Stazione vite',     40.9068, 17.0341, -63),
        ('02:B1:05:C1:1B:03', 'Stazione ciliegio', 40.9041, 17.0352, -58)
    ) AS d (mac, nome, lat, lon, rssi);

    -- 5. una coltura sola per stazione
    INSERT INTO stazioni_colture (id_stazione, id_coltura)
    SELECT s.id_stazione, c.id_coltura
    FROM stazioni s
    JOIN colture c ON s.nome = 'Stazione ' || lower(c.nome_coltura)
    WHERE s.id_utente = v_utente AND s.mac LIKE '02:B1:05:C1:1B:%';

    -- 6. le misure, h è quante ore fa (0 vuol dire adesso).
    --    le stazioni sono vicine e hanno lo stesso meteo, ma ogni terreno reagisce a modo suo
    INSERT INTO misure (id_stazione, data_ricezione,
                        temperatura_aria, umidita_aria, temperatura_suolo, umidita_suolo,
                        ec_suolo, ph_suolo, azoto, fosforo, potassio,
                        scatti, dht_ok, npk_ok, rssi, uptime_s)
    SELECT id_stazione, orario,
           -- aria: più calda alle 14, più fredda alle 2, un po' più fresca quando piove
           round((11 + 1.2 * sin(2 * pi() * h / 190) + 3.2 * sin(2 * pi() * (ora_it - 8) / 24)
                  - CASE WHEN piove > 0 THEN 1 ELSE 0 END + (random() - 0.5) * 0.6)::numeric, 1),
           round(least(90, 72 - 10 * sin(2 * pi() * (ora_it - 8) / 24)
                  + CASE WHEN piove > 0 THEN 12 ELSE 0 END + (random() - 0.5) * 4)::numeric, 1),
           -- suolo: cambia meno dell'aria e in ritardo
           round((10.5 + 0.6 * sin(2 * pi() * h / 190) + sin(2 * pi() * (ora_it - 11) / 24)
                  + (random() - 0.5) * 0.3)::numeric, 1),
           umid,
           (ec_base + umid * 16)::int,               -- con più acqua c'è più conducibilità
           round((ph + (random() - 0.5) * 0.16)::numeric, 1),
           ((ec_base + umid * 16) / 20)::int,        -- NPK stimato dalla conducibilità, come la sonda vera
           ((ec_base + umid * 16) / 40)::int,
           ((ec_base + umid * 16) / 10)::int,
           round((piove * (4 + random() * 4))::numeric)::int,   -- scatti del pluviometro
           true, true,
           rssi + (random() * 6 - 3)::int,
           2592000 - h * 3600
    FROM (
        SELECT s.id_stazione, g.h, p.ph, p.ec_base, p.rssi, m.piove,
               now() - g.h * interval '1 hour' AS orario,
               extract(hour FROM (now() - g.h * interval '1 hour') AT TIME ZONE 'Europe/Rome') AS ora_it,
               round((p.umid_base + p.salita * m.acqua + (random() - 0.5) * 0.6)::numeric, 1) AS umid
        FROM (VALUES
            -- umid_base è il terreno asciutto, salita sono i punti presi con la pioggia di ieri,
            -- tau le ore che ci mette ad asciugarsi (più è alto più il terreno drena male)
            ('02:B1:05:C1:1B:01', 21, 8,  120, 7.3, 380, -54),
            ('02:B1:05:C1:1B:02', 20, 8,  130, 8.2, 450, -63),
            ('02:B1:05:C1:1B:03', 27, 15, 150, 6.9, 420, -58)
        ) AS p (mac, umid_base, salita, tau, ph, ec_base, rssi)
        JOIN stazioni s ON s.mac = p.mac
        CROSS JOIN generate_series(0, 719) AS g (h)
        CROSS JOIN LATERAL (
            -- 4 piogge, per ognuna inizio (ore fa), durata (ore) e forza. La più forte è iniziata 20 ore fa.
            -- acqua è quanta ne resta nel terreno: sale mentre piove e poi cala piano
            SELECT sum(CASE WHEN g.h > e.inizio THEN 0
                            WHEN e.inizio - g.h < e.durata
                                THEN e.forza * (e.inizio - g.h) / e.durata
                            ELSE e.forza * exp(-(e.inizio - g.h - e.durata) / p.tau::float8)
                       END) AS acqua,
                   sum(CASE WHEN g.h <= e.inizio AND e.inizio - g.h < e.durata
                            THEN e.forza ELSE 0 END) AS piove
            FROM (VALUES (20, 10, 1.0::float8), (216, 12, 0.4), (440, 10, 0.6), (625, 8, 0.3))
                 AS e (inizio, durata, forza)
        ) AS m
    ) AS valori;

    -- 7. il colore della carta e la causa, con la stessa frase che scriverebbe StatoService
    UPDATE stazioni SET stato = 'VERDE', causa_stato = NULL
    WHERE mac = '02:B1:05:C1:1B:01';

    UPDATE stazioni s
    SET stato = 'GIALLO',
        causa_stato = format('Vite: pH del suolo sopra il massimo (%s, ideale %s–%s)',
                             m.ph_suolo, c.ph_min, c.ph_max)
    FROM misure m, colture c
    WHERE s.mac = '02:B1:05:C1:1B:02' AND c.nome_coltura = 'Vite'
      AND m.id_stazione = s.id_stazione AND m.data_ricezione = now();

    UPDATE stazioni s
    SET stato = 'ROSSO',
        causa_stato = format('Ciliegio: umidità del suolo sopra il massimo (%s, ideale %s–%s)',
                             m.umidita_suolo, c.umid_suolo_min, c.umid_suolo_max)
    FROM misure m, colture c
    WHERE s.mac = '02:B1:05:C1:1B:03' AND c.nome_coltura = 'Ciliegio'
      AND m.id_stazione = s.id_stazione AND m.data_ricezione = now();

    -- 8. due consigli per stazione (i testi li abbiamo scritti a mano, non vengono da Gemini).
    --    i "dati analizzati" sono quelli della misura di quel momento (ore_fa)
    INSERT INTO suggerimenti (id_stazione, tipo_analisi, urgenza, titolo, testo,
                              parametri_passati, data_creazione)
    SELECT s.id_stazione, k.tipo, k.urgenza, k.titolo,
           replace(replace(k.testo, '{umid}', m.umidita_suolo::text), '{ph}', m.ph_suolo::text),
           jsonb_build_object(
               'statoCalcolato', k.stato,
               'causaStato', replace(replace(k.causa, '{umid}', m.umidita_suolo::text), '{ph}', m.ph_suolo::text),
               'temperaturaAria', m.temperatura_aria, 'umiditaAria', m.umidita_aria,
               'temperaturaSuolo', m.temperatura_suolo, 'umiditaSuolo', m.umidita_suolo,
               'phSuolo', m.ph_suolo, 'ecSuolo', m.ec_suolo,
               'azoto', m.azoto, 'fosforo', m.fosforo, 'potassio', m.potassio,
               'colture', jsonb_build_array(k.coltura)),
           m.data_ricezione
    FROM (VALUES
        ('02:B1:05:C1:1B:01', 'Olivo', 26, 'MANUALE', 'INFO', 'VERDE', NULL,
         'Oliveto in buone condizioni',
         'L''umidità del suolo è al {umid}% e il pH è {ph}: entrambi nei valori ideali per l''olivo. Non serve irrigare. Continua a controllare l''umidità dopo le prossime piogge, perché l''olivo teme il ristagno.'),
        ('02:B1:05:C1:1B:01', 'Olivo', 122, 'MANUALE', 'INFO', 'VERDE', NULL,
         'Nessuna irrigazione necessaria',
         'Con un''umidità del suolo del {umid}% l''olivo ha acqua a sufficienza e in questa stagione ne consuma poca. Puoi rimandare l''irrigazione.'),
        ('02:B1:05:C1:1B:02', 'Vite', 7, 'AUTOMATICA', 'ATTENZIONE', 'GIALLO',
         'Vite: pH del suolo sopra il massimo ({ph}, ideale 6–8)',
         'pH alto: attenzione al ferro',
         'Il pH del suolo è {ph}, poco sopra il massimo ideale di 8 per la vite. In un terreno così alcalino la pianta assorbe meno ferro e in primavera le foglie giovani possono ingiallire. Conferma il valore con un''analisi di laboratorio prima di intervenire. L''umidità del suolo ({umid}%) è invece corretta.'),
        ('02:B1:05:C1:1B:02', 'Vite', 98, 'MANUALE', 'ATTENZIONE', 'GIALLO',
         'Vite: pH del suolo sopra il massimo ({ph}, ideale 6–8)',
         'pH ancora sopra la soglia',
         'Il pH resta a {ph}. Non è un''emergenza: alla ripresa vegetativa controlla il colore delle foglie e, se ingialliscono tra le nervature, chiedi a un tecnico se serve del ferro chelato.'),
        ('02:B1:05:C1:1B:03', 'Ciliegio', 10, 'AUTOMATICA', 'PERICOLO', 'ROSSO',
         'Ciliegio: umidità del suolo sopra il massimo ({umid}, ideale 20–35)',
         'Rischio ristagno sul ciliegio',
         'Dopo la pioggia l''umidità del suolo è salita al {umid}%, ben oltre il massimo ideale del 35%. Il ciliegio sopporta male il ristagno: le radici restano senza ossigeno e possono marcire. Sospendi ogni irrigazione, controlla che l''acqua defluisca dai solchi di scolo ed evita di entrare con i mezzi finché il terreno non si asciuga.'),
        ('02:B1:05:C1:1B:03', 'Ciliegio', 74, 'MANUALE', 'INFO', 'VERDE', NULL,
         'Ciliegio in equilibrio',
         'L''umidità del suolo è al {umid}% e il pH è {ph}, nei valori ideali per il ciliegio. Non serve irrigare. Prima delle prossime piogge conviene pulire i solchi di scolo.')
    ) AS k (mac, coltura, ore_fa, tipo, urgenza, stato, causa, titolo, testo)
    JOIN stazioni s ON s.mac = k.mac
    JOIN misure m ON m.id_stazione = s.id_stazione
                 AND m.data_ricezione = now() - k.ore_fa * interval '1 hour';
END $$;

-- per controllare: 3 righe, 720 misure e 2 consigli ciascuna, stati VERDE, GIALLO e ROSSO.
-- piano deve essere 'Pro', sennò il grafico a 30 giorni non si apre
SELECT s.nome, s.stato, s.causa_stato,
       (SELECT count(*) FROM misure m WHERE m.id_stazione = s.id_stazione)       AS misure,
       (SELECT count(*) FROM suggerimenti g WHERE g.id_stazione = s.id_stazione) AS consigli,
       (SELECT p.nome FROM abbonamenti a JOIN piani p ON p.id_piano = a.id_piano
        WHERE a.id_utente = s.id_utente AND a.stato = 'ATTIVO')                  AS piano
FROM stazioni s
WHERE s.mac LIKE '02:B1:05:C1:1B:%'
ORDER BY s.id_stazione;
