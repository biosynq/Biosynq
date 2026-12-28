# BIOSYNQ

> *Understand nature, predict change.*

**BIOSYNQ** è una piattaforma web per il monitoraggio delle coltivazioni. Stazioni con sensori, installate nei campi, misurano dati relativi a suolo, aria e pioggia e inviano i dati a un backend; l'utente li consulta da una dashboard (anche da smartphone) e riceve consigli agronomici generati da un modello di intelligenza artificiale.

Progetto del corso di **Ingegneria del Software e Fondamenti Web** — Politecnico di Bari, a.a. 2026/2027.

**Sito online:** https://biosynq-sweq.onrender.com

---

## Indice

1. [Il problema](#il-problema)
2. [Funzionalità](#funzionalità)
3. [Architettura](#architettura)
4. [Tecnologie](#tecnologie)
5. [Struttura della repository](#struttura-della-repository)
6. [Provare il sito online](#provare-il-sito-online)
7. [Avvio in locale](#avvio-in-locale)
8. [La stazione](#la-stazione)
9. [API REST](#api-rest)
10. [Sicurezza](#sicurezza)
11. [Limiti noti e sviluppi futuri](#limiti-noti-e-sviluppi-futuri)
12. [Team](#team)
13. [Uso dell'intelligenza artificiale nello sviluppo](#uso-dellintelligenza-artificiale-nello-sviluppo)

---

## Il problema

Il progetto nasce da un'esigenza reale della **Società Agricola Fanizza** di Fasano (BR): sapere dai propri dispositivi se un campo lontano è troppo bagnato per lavorarci, se e quanto ha piovuto (per non irrigare a vuoto) e come stanno pH e nutrienti del terreno. Un dispositivo commerciale provato in precedenza misurava solo l'umidità e si disconnetteva spesso.

## Funzionalità

**Per l'utente**
- **Registrazione con conferma via email**, accesso, uscita, recupero della password.
- **Panoramica** di tutte le stazioni: stato complessivo (anello della salute), stazioni che richiedono attenzione, filtri per **stato, campo e coltura**, ricerca, vista a griglia o a elenco.
- **Stato a colori** di ogni stazione (verde / giallo / rosso / grigio se offline), calcolato confrontando l'ultima misura con le soglie ideali della coltura; con più colture vale quella nello stato peggiore.
- **Pagina della stazione**: indicatori con le soglie della coltura, valori di suolo e aria, nutrienti (indicativi), stato Online/Offline, diagnostica dei sensori, **grafici storici** (24 ore, 7 giorni, 30 giorni) ed **esportazione CSV**.
- **Consigli dell'AI**: analisi automatica quando un'anomalia persiste (3 letture di allerta consecutive, poi 24 ore di pausa) e pulsante per richiedere un'analisi manuale, con contatore delle richieste rimaste. Ogni consiglio mostra nella sezione sottostante **i dati su cui si basa**.
- **"Misura ora"**: chiede alla stazione una lettura immediata (massimo 5 al giorno) che l'utente potrà visualizzare sulla base del tempo di heartbeat (default=60s).
- **Campi**: creazione, rinomina, eliminazione e disegno del **perimetro** sulla mappa.
- **Mappa** delle stazioni e dei campi, con colori per stato (disponibile con almeno 2 stazioni).
- **Aggiungi stazione**: procedura guidata per collegare una nuova stazione al proprio account e attivarla (nome, campo, colture, posizione).
- **Piani Free e Pro** con limiti diversi (vedi sotto) e pagina **Piani e acquisti**: per ora il passaggio al piano Pro e l'acquisto di una stazione si richiedono al team vendite di BIOSYNQ (biosynqunpc@gmail.com), senza pagamenti sul sito.

**Piani**

| | Free | Pro |
|---|---|---|
| Stazioni | 1 | 10 |
| Campi | 1 | illimitati |
| Storico nei grafici | 7 giorni | 30 giorni |
| Analisi AI manuali | 1 al giorno per stazione | 3 al giorno per stazione |
| Costo (informativo, nessun pagamento reale) | gratuito | 9,90 €/mese |

## Architettura

```
[Stazione ESP32-S3]  ── Wi-Fi + HTTPS ──>  [Backend Spring Boot]  ──>  [PostgreSQL su Supabase]
  sonda suolo 7-in-1 (RS485)                 (monolite, API REST)
  DHT11 (aria)                                      │      ▲
  pluviometro a vaschetta                           │      │
                                                    ▼      │
                                      [Google Gemini: consigli AI]
                                                    │
[Browser: React] <── HTTPS (API REST, JSON) ────────┘
```

- **Un solo backend** Java/Spring Boot **monolitico**, con **un'unica API REST** usata sia dalle stazioni sia dal sito.
- Il **sito non accede mai direttamente al database**: passa sempre dall'API.
- In produzione (Render) lo stesso servizio serve **sia l'API sia il sito React** già compilato: un'unica immagine Docker costruita dal `Dockerfile`.
- Il backend è organizzato a livelli: `controller` (indirizzi) → `service` (logica) → `repository` (accesso al database) → `entity` (tabelle), con i `dto` come formato dei dati scambiati.

## Tecnologie

| Parte | Tecnologie |
|---|---|
| Frontend | React 19, Vite 8, React Router 8, Recharts 3 (grafici), Leaflet 1.9 + React Leaflet 5 con mappe OpenStreetMap, CSS semplice |
| Backend | Java 25, Spring Boot 4.1 (Web, Data JPA, Security, Validation), Maven |
| Database | PostgreSQL su Supabase (piano gratuito, regione UE) |
| Intelligenza artificiale | Google Gemini (`gemini-3.5-flash-lite`) via API REST |
| Email | Brevo (API web, modelli di email) |
| Stazione | ESP32-S3, sonda suolo SoilSensor 7-in-1 (umidità, temperatura, EC, pH, N, P, K), DHT11, pluviometro a vaschetta basculante|
| Hosting | Render (piano gratuito, Docker), pubblicazione automatica dal ramo `main` |

## Struttura della repository

```
backend/                 API REST in Spring Boot
  src/main/java/com/biosynq/backend/
    config/                regole di sicurezza
    controller/            indirizzi HTTP
    service/               logica: stato delle stazioni, AI, email, campi, piani, attivazione...
    repository/            accesso al database (Spring Data JPA)
    entity/                le tabelle come classi Java
    dto/                   i dati scambiati con sito e stazioni
    util/                  strumenti comuni (TokenUtil: token casuali e impronte SHA-256)
  src/main/resources/
    application.properties configurazione (database, porta, sessione)
    firmware/              ultima versione del firmware distribuita alle stazioni (stazione.bin + stazione.properties)
  src/test/                test automatici
  .env.example             modello del file dei segreti
frontend/                sito React
  src/pages/               le pagine (una per indirizzo)
  src/components/          pezzi riutilizzati (menu, carte, grafici, consigli AI, mappe...)
  src/logica/              funzioni senza grafica (soglie, testi, esportazione CSV)
  src/assets/              logo
  src/api.js               tutte le chiamate al backend
  src/App.jsx              elenco delle pagine (React Router)
  public/                  icona del sito
database/                script SQL: 01 tabelle, 02 dati iniziali (colture e piani), 03–04 dati di prova
firmware/
  espfw/                   firmware della stazione (espfw.ino, partizioni della memoria, modello di segreti.h)
  pubblica.mjs             compila, firma e prepara un aggiornamento del firmware da distribuire a distanza
Dockerfile               costruzione dell'immagine per Render (sito + backend in un solo servizio)
.dockerignore            file esclusi dall'immagine (segreti, firmware, script SQL, dipendenze)
```

## Provare il sito online

1. Apri **https://biosynq-sweq.onrender.com**.
   > Il piano gratuito di Render spegne il servizio dopo 15 minuti senza richieste: la prima apertura può richiedere **fino a 5 minuti**. Quando almeno una stazione è accesa, il servizio resta sveglio.
2. Accedi con l'account dimostrativo **Pro** `prova@test.it` (la password viene fornita a parte) oppure crea un nuovo account: arriverà un'email di conferma.

L'account dimostrativo contiene tre stazioni con 30 giorni di dati: una in salute, una in attenzione, una in pericolo.

## Avvio in locale

**Requisiti:** JDK 25, Node.js 24, un database PostgreSQL (es. un progetto Supabase).

1. **Database** — eseguire in ordine `database/01_tabelle.sql` e `database/02_dati_iniziali.sql` (in Supabase: *SQL Editor*).
2. **Segreti** — copiare `backend/.env.example` in `backend/.env` e inserire i valori:

   | Variabile | A cosa serve | Obbligatoria |
   |---|---|---|
   | `DB_PASSWORD` | password del database | sì |
   | `GEMINI_API_KEY` | consigli AI | no (senza, l'AI non risponde) |
   | `BREVO_API_KEY` | email di conferma e recupero password | no (senza, le email non partono) |
   | `SHOW_SQL` | `true` = mostra le query nel terminale | no |

   L'indirizzo del database è in `backend/src/main/resources/application.properties`. Il file `.env` è escluso da git.
3. **Backend** — dalla cartella `backend`:
   ```
   ./mvnw spring-boot:run
   ```
   Parte su `http://localhost:8080`.
4. **Frontend** — dalla cartella `frontend`:
   ```
   npm install
   npm run dev
   ```
   Apri `http://localhost:5173`. Vite inoltra al backend le chiamate che iniziano con `/api`.

**In produzione (Render)** le stesse variabili si impostano nel pannello del servizio, più `SITO_INDIRIZZO` (indirizzo del sito, usato nei link delle email) e, facoltative, `COOKIE_SICURO=true` e `FIRMWARE_STAZIONI` (a quali stazioni proporre un aggiornamento del firmware).

## La stazione

- La stazione misura ogni ora e manda un segnale di vita ("heartbeat") ogni minuto; il backend la considera offline dopo due heartbeat mancati più qualche secondo di margine.
- Si configura dal telefono: tenendo premuto il tasto BOOT si apre il portale Wi-Fi `Stazione_Meteo_XXXX`, dove si inseriscono il Wi-Fi dell'azienda, l'indirizzo del server e la **chiave stazioni** dell'utente (dal Profilo del sito). La stazione compare poi in *Aggiungi stazione*, dove l'utente la attiva.
- Comunicazione in **HTTPS** con verifica del certificato; se manca la rete le misure vengono conservate e inviate al ritorno della connessione.
- Gli aggiornamenti del firmware possono essere distribuiti a distanza e sono **firmati digitalmente**: la stazione installa solo versioni preparate dal team.
- Per compilare il firmware serve il file `firmware/espfw/segreti.h` (escluso da git): lo schema è in `segreti.h.example`.

## API REST

Tutti gli indirizzi iniziano con `/api`. Quelli del sito richiedono il login (sessione con cookie), tranne dove indicato.

| Metodo e indirizzo | Uso |
|---|---|
| `POST /v1/auth/registrazione`, `/login`, `/conferma`, `/rimanda-conferma`, `/password-dimenticata`, `/nuova-password` | account (senza login) |
| `GET /v1/auth/me`, `POST /v1/auth/me/chiave`, `POST /v1/auth/logout` | profilo, nuova chiave stazioni, uscita |
| `GET /v1/stazioni`, `GET /v1/stazioni/{id}`, `PUT /v1/stazioni/{id}` | carte della panoramica, dettaglio, modifica |
| `GET /v1/stazioni/{id}/misure?periodo=24h\|7g\|30g` | punti dei grafici |
| `GET`/`POST /v1/stazioni/{id}/suggerimenti`, `GET /v1/stazioni/{id}/richieste-ai` | consigli AI e contatore |
| `GET`/`POST /v1/stazioni/{id}/misura-ora`, `GET /v1/stazioni/{id}/connessione` | lettura immediata, stato Online/Offline |
| `GET /v1/stazioni/in-attesa`, `POST /v1/stazioni/{id}/attiva` | collegamento di una nuova stazione |
| `GET`/`POST /v1/campi`, `PUT`/`DELETE /v1/campi/{id}`, `PUT /v1/campi/{id}/perimetro` | campi |
| `GET /v1/colture` | colture e soglie (senza login) |
| `POST /v1/station` | protocollo delle stazioni: `registrazione`, `heartbeat`, `dati`, `firmware` (autenticazione con id, MAC e token) |
| `GET /ping` | controllo che il servizio sia attivo (senza login) |

## Sicurezza

- Password salvate con **BCrypt**; sessione nuova a ogni accesso; massimo **5 tentativi di login** sbagliati per account, poi 15 minuti di blocco.
- Ogni richiesta controlla che stazioni, campi e consigli appartengano all'utente che li chiede.
- Token delle stazioni, chiavi e link delle email sono casuali (192 bit); nel database se ne salva solo l'impronta SHA-256.
- Valori dei sensori impossibili (es. pH fuori da 0–14) vengono scartati.
- Email limitate a 1 al minuto e 5 al giorno per utente.
- Row Level Security attiva su tutte le tabelle di Supabase; il sito non usa mai direttamente il database.
- HTTPS obbligatorio

## Limiti noti e sviluppi futuri

**Limiti noti del prototipo**
- Le sessioni sono in memoria: a ogni riavvio o nuova versione del servizio bisogna rientrare.
- Il piano gratuito di Render mette il servizio in pausa senza traffico (prima apertura lenta).
- Nessun limite di richieste per indirizzo IP (il limite di login è per account).
- Test automatici solo per la logica dell'analisi AI automatica.
- La stazione del prototipo è alimentata da rete elettrica (niente deep sleep né batteria).
- I valori di pH, azoto, fosforo e potassio sono **stimati** dalla sonda e vanno considerati indicativi; i consigli dell'AI sono indicativi e non sostituiscono un agronomo.

**Sviluppi futuri** (dichiarati nello stato dell'arte): app installabile con notifiche push, LoRaWAN e MQTT per i campi senza Wi-Fi, sonde a più profondità, batteria e pannello solare, elettrovalvole per l'irrigazione, mappa condivisa tra più utenti, architettura RAG per i consigli.

## Team

| | Ruolo |
|---|---|
| **Francesco Canelli** | Frontend React; backend per il sito (account e conferma email, stazioni, grafici, campi, piani, attivazione); schema del database |
| **Gabriele Barberio** | Stazione ESP32 e firmware; protocollo e backend delle stazioni; messa online su Render; grafica del sito |
| **Mirko Disanto** | Modulo di intelligenza artificiale (analisi automatica e manuale con Gemini) |

## Uso dell'intelligenza artificiale nello sviluppo


Tutte le scelte progettuali sono del gruppo, e ogni membro conosce la propria parte di codice.

- **Francesco Canelli** ha usato **Claude** (Anthropic, tramite Claude Code) come assistente per
  frontend, backend del sito: assistenza alla scrittura del codice dei concetti nuovi e allo studio di essi (React, Spring Boot), revisione del codice, controlli di sicurezza e di usabilità.
- **Gabriele Barberio**: ha usato **Claude** (Anthropic, tramite Claude Code) come assistente per
  firmware, backend ed estetica del sito: assistenza alla scrittura del codice dei concetti nuovi (Spring Boot), revisione del codice, controlli di sicurezza e di usabilità.
- **Mirko Disanto**: ha usato **Gemini** (Google, tramite IDE Antigravity) come assistente per
  AI: assistenza alla scrittura del codice dei concetti nuovi (Spring Boot, Integrazione AI su software), revisione del codice.
