// Tutte le chiamate al backend in un posto solo.
// Le pagine non sanno COME si parla col backend: chiamano solo queste funzioni
// (es. await caricaStazioni()). Se un giorno cambia un indirizzo, si cambia solo qui.
//
// Gli indirizzi iniziano con /api: in sviluppo il proxy di Vite (vite.config.js)
// li gira al backend su localhost:8080; su Render sarà lo stesso server.

// Funzione "privata" (non esportata) usata da tutte le altre: fa la richiesta e controlla la risposta.
// async = dentro si può usare await, cioè "aspetta che arrivi la risposta prima di andare avanti".
async function richiesta(indirizzo, opzioni = {}) {
  let risposta
  try {
    // fetch = il "curl" del browser. Il cookie del login viene mandato da solo:
    // per il browser la richiesta va allo stesso sito (grazie al proxy).
    risposta = await fetch(indirizzo, opzioni)
  } catch {
    // fetch lancia un errore solo se la richiesta non parte proprio (es. internet assente).
    throw new ErroreApi(0, 'Server non raggiungibile')
  }

  // ok = codice tra 200 e 299 (es. 200 OK, 201 Created). Altrimenti è un errore.
  if (!risposta.ok) {
    // 500 e oltre = problema del server; in sviluppo il proxy di Vite risponde 500
    // anche quando il backend è spento.
    if (risposta.status >= 500) {
      throw new ErroreApi(risposta.status, 'Server non raggiungibile')
    }
    throw new ErroreApi(risposta.status, 'Richiesta rifiutata')
  }

  // 204 No Content = "fatto, ma non ti mando niente" (es. dopo DELETE): non c'è un JSON da leggere,
  // e .json() su un corpo vuoto darebbe errore. Restituiamo null.
  if (risposta.status === 204) {
    return null
  }

  // .json() legge il corpo della risposta e lo trasforma da testo JSON a oggetto/array JavaScript.
  // Anche lui va aspettato (await): il corpo può arrivare un po' dopo l'intestazione.
  return await risposta.json()
}

// Un errore con dentro anche il codice HTTP (401, 403, 500...), così le pagine possono
// decidere cosa fare: es. 401 = non sei loggato → vai al login.
// "extends Error" = è un errore normale di JavaScript con in più il campo "stato" (come in Java).
export class ErroreApi extends Error {
  constructor(stato, messaggio) {
    super(messaggio)
    this.stato = stato
  }
}

// POST /api/v1/auth/login → se va bene il browser riceve il cookie e ci arriva il profilo.
// Se email o password sono sbagliate il backend risponde 401 → ErroreApi con stato 401.
export function login(email, password) {
  return richiesta('/api/v1/auth/login', {
    method: 'POST',
    // Diciamo al backend che il corpo è JSON (come -H "Content-Type: ..." in curl).
    headers: { 'Content-Type': 'application/json' },
    // JSON.stringify trasforma l'oggetto JavaScript in testo JSON: {"email":"...","password":"..."}
    // { email, password } è una scorciatoia per { email: email, password: password }.
    body: JSON.stringify({ email, password }),
  })
}

// POST /api/v1/auth/registrazione → crea l'utente (201) e restituisce il suo profilo.
// Il backend NON fa entrare l'utente: l'account va prima confermato col link dell'email.
// 409 = esiste già un account con questa email; 400 = dati non validi (es. password corta).
export function registrazione(nomeUtente, email, password) {
  return richiesta('/api/v1/auth/registrazione', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    // I nomi dei campi devono essere uguali a quelli di RegistrazioneDto nel backend.
    body: JSON.stringify({ nomeUtente, email, password }),
  })
}

// POST /api/v1/auth/conferma → 204 = account confermato (anche se lo era già).
// 400 = link non valido (codice inventato o tagliato); 410 = link scaduto o già usato.
export function confermaEmail(codice) {
  return richiesta('/api/v1/auth/conferma', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ codice }),
  })
}

// POST /api/v1/auth/rimanda-conferma → 204 SEMPRE (anche se l'email non esiste: così nessuno scopre chi è registrato).
// 503 = l'email c'era ma Brevo non l'ha mandata (per richiesta() è un errore "Server non raggiungibile").
export function rimandaConferma(email) {
  return richiesta('/api/v1/auth/rimanda-conferma', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ email }),
  })
}

// POST /api/v1/auth/password-dimenticata → 204 SEMPRE (come rimandaConferma); 503 = email non partita.
export function passwordDimenticata(email) {
  return richiesta('/api/v1/auth/password-dimenticata', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ email }),
  })
}

// POST /api/v1/auth/nuova-password → 204 = cambiata; 400 = link non valido; 410 = link scaduto o già usato.
export function nuovaPassword(codice, password) {
  return richiesta('/api/v1/auth/nuova-password', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ codice, password }),
  })
}

// GET /api/v1/auth/me → il profilo dell'utente loggato, oppure 401 se non lo è.
export function chiSonoIo() {
  return richiesta('/api/v1/auth/me')
}

// POST /api/v1/auth/me/chiave → il backend genera una nuova chiave per le stazioni
// e risponde con il profilo aggiornato (stessa forma di chiSonoIo).
// POST e non GET perché cambia il database. Niente corpo: l'utente il backend lo sa dal cookie.
export function rigeneraChiave() {
  return richiesta('/api/v1/auth/me/chiave', { method: 'POST' })
}

// POST /api/v1/auth/logout → il server butta la sessione, il cookie non vale più.
// Il backend risponde 200 senza corpo: per questo non usiamo richiesta() (che leggerebbe un JSON vuoto).
export async function logout() {
  await fetch('/api/v1/auth/logout', { method: 'POST' })
}

// GET /api/v1/stazioni → l'array delle carte della Home (vedi CartaStazioneDto nel backend).
export function caricaStazioni() {
  return richiesta('/api/v1/stazioni')
}

// GET /api/v1/stazioni/{id} → i dati della pagina di UNA stazione (vedi DettaglioStazioneDto):
// { carta: {...gli stessi campi della carta della Home...}, colture: [{ coltura, stato, causa }, ...] }
// Se la stazione non esiste o è di un altro utente il backend risponde 404 → ErroreApi con stato 404.
export function caricaDettaglio(id) {
  // Il backtick ` permette di inserire la variabile nel testo: con id = 2 → '/api/v1/stazioni/2'
  return richiesta(`/api/v1/stazioni/${id}`)
}

// PUT /api/v1/stazioni/{id} → modifica nome, campo e colture (vedi ModificaStazioneDto nel backend).
// dati = { nome, idCampo, idColture: [1, 2] }. Risponde con la pagina aggiornata (come caricaDettaglio).
// 400 = dati non validi, 404 = stazione non tua, 409 = stazione ancora in attesa di attivazione.
export function modificaStazione(id, dati) {
  return richiesta(`/api/v1/stazioni/${id}`, {
    method: 'PUT',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify(dati),
  })
}

// GET /api/v1/stazioni/in-attesa → le stazioni registrate dall'ESP32 ma non ancora attivate
// (endpoint di Gabri, AttivazioneStazioneController). [] = non è arrivata ancora nessuna.
// Ogni stazione: { idStazione, mac, firmwareVersion, ultimoContatto, ultimoRssi }
export function caricaStazioniInAttesa() {
  return richiesta('/api/v1/stazioni/in-attesa')
}

// POST /api/v1/stazioni/{id}/attiva → la stazione in attesa diventa ATTIVA.
// dati = gli stessi della modifica: { nome, idCampo, idColture, latitudine, longitudine }.
// 400 = dati non validi, 404 = stazione non tua, 409 = non è più in attesa (es. doppio clic).
export function attivaStazione(id, dati) {
  return richiesta(`/api/v1/stazioni/${id}/attiva`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify(dati),
  })
}

// POST /api/v1/stazioni/{id}/misura-ora → chiede alla stazione una lettura immediata.
// 204 = richiesta in coda (la misura arriva dopo, entro un minuto circa);
// 409 = stazione offline, 429 = finite le letture di oggi.
export function misuraOra(id) {
  return richiesta(`/api/v1/stazioni/${id}/misura-ora`, { method: 'POST' })
}

// GET allo stesso indirizzo → { rimaste, limite }: quante letture immediate restano oggi.
export function caricaLettureForzate(id) {
  return richiesta(`/api/v1/stazioni/${id}/misura-ora`)
}

// GET /api/v1/stazioni/{id}/connessione → { online, ultimoContatto }: la targhetta Online / Offline.
export function caricaConnessione(id) {
  return richiesta(`/api/v1/stazioni/${id}/connessione`)
}

// GET /api/v1/colture → tutte le colture con le soglie (uguali per tutti gli utenti).
// Servono per le caselle della pagina di modifica.
export function caricaColture() {
  return richiesta('/api/v1/colture')
}

// GET /api/v1/stazioni/{id}/misure?periodo=24h|7g|30g → i punti dei grafici (vedi PuntoGraficoDto):
// [{ orario, umiditaSuolo, temperaturaAria, ..., pioggiaMm }, ...]
// 24h = una misura per punto; 7g/30g = un punto per giorno con le medie.
export function caricaMisure(id, periodo) {
  // Dopo il "?" ci sono i parametri facoltativi: nel backend li legge @RequestParam.
  return richiesta(`/api/v1/stazioni/${id}/misure?periodo=${periodo}`)
}

// GET /api/v1/stazioni/{id}/suggerimenti → i consigli dell'AI della stazione, dal più recente
// (endpoint di Mirko, SuggerimentoController). Ogni consiglio:
// { tipoAnalisi, urgenza, titolo, testo, parametriPassati, dataCreazione, ... }
export function caricaSuggerimenti(id) {
  return richiesta(`/api/v1/stazioni/${id}/suggerimenti`)
}

// POST /api/v1/stazioni/{id}/suggerimenti → il bottone "Chiedi un consiglio" (requisito AI-2).
// STESSO indirizzo di caricaSuggerimenti: cambia solo il TIPO di richiesta (POST invece di GET),
// e il backend lo collega a un metodo diverso (@PostMapping invece di @GetMapping).
// Non serve un corpo: la stazione è già nell'indirizzo e l'utente lo dice il cookie.
// Risposta: UN consiglio (stessa forma di quelli dell'elenco).
// Errori: 429 = finite le richieste di oggi, 400 = la stazione non ha ancora misure.
export function chiediConsiglio(id) {
  return richiesta(`/api/v1/stazioni/${id}/suggerimenti`, { method: 'POST' })
}

// GET /api/v1/stazioni/{id}/richieste-ai → { rimaste, limite }: il contatore accanto al bottone (FE-6).
export function caricaRichiesteAi(id) {
  return richiesta(`/api/v1/stazioni/${id}/richieste-ai`)
}

// ----- CAMPI (CampoController nel backend) -----
// Stesso indirizzo /api/v1/campi, 4 TIPI di richiesta → 4 metodi diversi nel backend.
// Ogni campo arriva così: { idCampo, nomeCampo, numeroStazioni }

// GET /api/v1/campi → l'array dei campi dell'utente loggato.
export function caricaCampi() {
  return richiesta('/api/v1/campi')
}

// POST /api/v1/campi → crea un campo (201) e risponde con il campo nuovo.
// 409 = esiste già un tuo campo con questo nome.
export function creaCampo(nomeCampo) {
  return richiesta('/api/v1/campi', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    // Il nome della chiave deve essere uguale a quello di NomeCampoDto nel backend.
    body: JSON.stringify({ nomeCampo }),
  })
}

// PUT /api/v1/campi/{id} → cambia il nome e risponde con il campo aggiornato.
// Stesso corpo della creazione: il backend usa lo stesso NomeCampoDto. 409 = nome già usato.
export function rinominaCampo(id, nomeCampo) {
  return richiesta(`/api/v1/campi/${id}`, {
    method: 'PUT',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ nomeCampo }),
  })
}

// PUT /api/v1/campi/{id}/perimetro → il campo aggiornato.
// punti = [{ lat, lng }, ...] in ordine di clic (almeno 3). 400 se sono meno di 3 o più di 100.
export function salvaPerimetro(id, punti) {
  return richiesta(`/api/v1/campi/${id}/perimetro`, {
    method: 'PUT',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ punti }),
  })
}

// DELETE /api/v1/campi/{id} → 204 senza corpo (richiesta() restituisce null).
// 409 = il campo ha ancora delle stazioni e non si può eliminare.
export function eliminaCampo(id) {
  return richiesta(`/api/v1/campi/${id}`, { method: 'DELETE' })
}
