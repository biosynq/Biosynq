// Qui ci sono tutte le chiamate al backend, in un posto solo.
// Le pagine non sanno come si parla col backend, chiamano solo queste funzioni
// (tipo await caricaStazioni()). Così se un giorno cambia un indirizzo lo cambiamo solo qui.
//
// Gli indirizzi iniziano tutti con /api. In sviluppo ci pensa il proxy di Vite (vite.config.js)
// a girarli al backend su localhost:8080, online invece il server è lo stesso

// Questa la usano tutte le altre funzioni: fa la richiesta e controlla la risposta.
// Non ha export davanti, quindi da fuori questo file non si vede.
// async vuol dire che dentro si può usare await, cioè "aspetta la risposta prima di andare avanti"

// quando in queste funzioni non viene specificato il metodo, si tratta sempre di GET
async function richiesta(indirizzo, opzioni = {}) {
  let risposta
  try {
    // fetch è il modo in cui il browser fa una richiesta a un indirizzo.
    // il cookie del login lo manda da solo, perché per il browser la richiesta va allo stesso sito (grazie al proxy)
    risposta = await fetch(indirizzo, opzioni)
  } catch {
    // fetch va nel catch solo se la richiesta non parte proprio, tipo quando manca internet
    throw new ErroreApi(0, 'Server non raggiungibile')
  }

  // risposta.ok è true se il codice è tra 200 e 299 (200, 201...), sennò è un errore
  if (!risposta.ok) {
    // da 500 in su è un problema del server. In sviluppo il proxy di Vite risponde 500
    // anche quando il backend è spento
    if (risposta.status >= 500) {
      throw new ErroreApi(risposta.status, 'Server non raggiungibile')
    }
    throw new ErroreApi(risposta.status, 'Richiesta rifiutata')
  }

  // 204 vuol dire "fatto, ma non ti mando niente" (succede per esempio dopo un DELETE).
  // non c'è nessun JSON da leggere e .json() su una risposta vuota darebbe errore, quindi restituiamo null
  if (risposta.status === 204) {
    return null
  }

  // .json() legge la risposta e la trasforma da testo JSON in un oggetto (o array) JavaScript.
  // anche questo va aspettato con await, perché il contenuto può arrivare un po' dopo
  return await risposta.json()
}

// Un errore che si porta dietro anche il codice HTTP (401, 403, 500...), così le pagine possono
// decidere cosa fare. Per esempio con 401 l'utente non è collegato e lo mandiamo al login.
// extends Error vuol dire che è un errore normale di JavaScript con in più il campo stato (come in Java).
// super(messaggio) chiama il costruttore di Error
export class ErroreApi extends Error {
  constructor(stato, messaggio) {
    super(messaggio)
    this.stato = stato
  }
}

// POST /api/v1/auth/login. Se va bene il browser riceve il cookie e noi il profilo.
// se email o password sono sbagliate il backend risponde 401 e arriva un ErroreApi con stato 401
export function login(email, password) {
  return richiesta('/api/v1/auth/login', {
    method: 'POST',
    // diciamo al backend che quello che mandiamo è JSON
    headers: { 'Content-Type': 'application/json' },
    // JSON.stringify trasforma l'oggetto JavaScript in testo JSON, viene fuori {"email":"...","password":"..."}.
    // scrivere { email, password } è una scorciatoia per { email: email, password: password }
    body: JSON.stringify({ email, password }),
  })
}

// POST /api/v1/auth/registrazione: crea l'utente (risponde 201) e restituisce il suo profilo.
// Però non lo fa entrare, prima deve confermare l'account col link dell'email.
// 409 se c'è già un account con questa email, 400 se i dati non vanno bene (tipo password troppo corta)
export function registrazione(nomeUtente, email, password) {
  return richiesta('/api/v1/auth/registrazione', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    // i nomi devono essere gli stessi di RegistrazioneDto nel backend
    body: JSON.stringify({ nomeUtente, email, password }),
  })
}

// POST /api/v1/auth/conferma. Risponde 204 se l'account è confermato (anche se lo era già),
// 400 se il link non è valido (codice inventato o tagliato), 410 se è scaduto o già usato
export function confermaEmail(codice) {
  return richiesta('/api/v1/auth/conferma', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ codice }),
  })
}

// POST /api/v1/auth/rimanda-conferma. Risponde sempre 204, anche se l'email non esiste,
// così nessuno può scoprire chi è registrato. 503 se l'email era giusta ma Brevo non l'ha mandata
// (per richiesta() diventa un errore "Server non raggiungibile")
export function rimandaConferma(email) {
  return richiesta('/api/v1/auth/rimanda-conferma', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ email }),
  })
}

// POST /api/v1/auth/password-dimenticata. Come rimandaConferma: sempre 204, e 503 se l'email non è partita
export function passwordDimenticata(email) {
  return richiesta('/api/v1/auth/password-dimenticata', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ email }),
  })
}

// POST /api/v1/auth/nuova-password. 204 se la password è cambiata, 400 se il link non è valido,
// 410 se è scaduto o già usato
export function nuovaPassword(codice, password) {
  return richiesta('/api/v1/auth/nuova-password', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ codice, password }),
  })
}

// GET /api/v1/auth/me, il profilo di chi è collegato, oppure 401 se non c'è nessuno
export function chiSonoIo() {
  return richiesta('/api/v1/auth/me')
}

// POST /api/v1/auth/me/chiave: il backend crea una chiave nuova per le stazioni
// e risponde col profilo aggiornato (fatto come quello di chiSonoIo).
// è POST e non GET perché cambia il database. Non mandiamo niente, chi è l'utente il backend lo sa dal cookie
export function rigeneraChiave() {
  return richiesta('/api/v1/auth/me/chiave', { method: 'POST' })
}

// POST /api/v1/auth/logout: il server butta via la sessione e il cookie non vale più.
// il backend risponde 200 ma senza niente dentro, per questo qui non usiamo richiesta() (proverebbe a leggere un JSON vuoto)
export async function logout() {
  await fetch('/api/v1/auth/logout', { method: 'POST' })
}

// GET /api/v1/stazioni, l'array con le carte della Home (vedi CartaStazioneDto nel backend)
export function caricaStazioni() {
  return richiesta('/api/v1/stazioni')
}

// GET /api/v1/stazioni/{id}, i dati della pagina di una stazione (vedi DettaglioStazioneDto):
//   { carta: {... come la carta della Home ...}, colture: [{ coltura, stato, causa }, ...] }
// se la stazione non esiste o è di un altro utente il backend risponde 404 (ErroreApi con stato 404)
export function caricaDettaglio(id) {
  // con il backtick ` si può mettere una variabile dentro il testo con ${}: se id è 2 viene '/api/v1/stazioni/2'
  return richiesta(`/api/v1/stazioni/${id}`)
}

// PUT /api/v1/stazioni/{id}, modifica nome, campo, colture e posizione (vedi ModificaStazioneDto nel backend).
// dati è tipo { nome, idCampo, idColture: [1, 2], latitudine, longitudine }.
// risponde con la pagina aggiornata, come caricaDettaglio.
// 400 se i dati non vanno bene, 404 se la stazione non è tua, 409 se è ancora in attesa di attivazione
export function modificaStazione(id, dati) {
  return richiesta(`/api/v1/stazioni/${id}`, {
    method: 'PUT',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify(dati),
  })
}

// GET /api/v1/stazioni/in-attesa, le stazioni che l'ESP32 ha registrato ma che non sono ancora attivate
// (l'endpoint è di Gabri, in AttivazioneStazioneController). Se non ne è arrivata nessuna torna [].
// ogni stazione è fatta così: { idStazione, mac, firmwareVersion, ultimoContatto, ultimoRssi }
export function caricaStazioniInAttesa() {
  return richiesta('/api/v1/stazioni/in-attesa')
}

// POST /api/v1/stazioni/{id}/attiva, la stazione in attesa diventa ATTIVA.
// i dati sono gli stessi della modifica: { nome, idCampo, idColture, latitudine, longitudine }.
// 400 se i dati non vanno bene, 404 se non è tua, 409 se non è più in attesa (magari per un doppio clic)
export function attivaStazione(id, dati) {
  return richiesta(`/api/v1/stazioni/${id}/attiva`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify(dati),
  })
}

// POST /api/v1/stazioni/{id}/misura-ora, chiede alla stazione di misurare subito.
// 204 vuol dire solo che la richiesta è in coda, la misura arriva dopo (più o meno entro un minuto).
// 409 se la stazione è offline, 429 se le letture di oggi sono finite
export function misuraOra(id) {
  return richiesta(`/api/v1/stazioni/${id}/misura-ora`, { method: 'POST' })
}

// GET allo stesso indirizzo, risponde { rimaste, limite }: quante letture immediate restano oggi
export function caricaLettureForzate(id) {
  return richiesta(`/api/v1/stazioni/${id}/misura-ora`)
}

// GET /api/v1/stazioni/{id}/connessione, risponde { online, ultimoContatto } per la targhetta Online / Offline
export function caricaConnessione(id) {
  return richiesta(`/api/v1/stazioni/${id}/connessione`)
}

// GET /api/v1/colture, tutte le colture con le loro soglie (sono uguali per tutti gli utenti).
// servono per le caselle da spuntare nella pagina di modifica
export function caricaColture() {
  return richiesta('/api/v1/colture')
}

// GET /api/v1/stazioni/{id}/misure?periodo=24h (oppure 7g o 30g), i punti dei grafici (vedi PuntoGraficoDto):
//   [{ orario, umiditaSuolo, temperaturaAria, ..., pioggiaMm }, ...]
// con 24h ogni punto è una misura, con 7g e 30g c'è un punto per giorno con le medie
export function caricaMisure(id, periodo) {
  // dopo il ? ci sono i parametri facoltativi, nel backend li legge @RequestParam
  return richiesta(`/api/v1/stazioni/${id}/misure?periodo=${periodo}`)
}

// GET /api/v1/stazioni/{id}/suggerimenti, i consigli dell'AI per la stazione, dal più recente
// (l'endpoint è di Mirko, in SuggerimentoController). Ogni consiglio è fatto così:
//   { tipoAnalisi, urgenza, titolo, testo, parametriPassati, dataCreazione, ... }
export function caricaSuggerimenti(id) {
  return richiesta(`/api/v1/stazioni/${id}/suggerimenti`)
}

// POST /api/v1/stazioni/{id}/suggerimenti, il bottone "Chiedi un consiglio" (requisito AI-2).
// L'indirizzo è lo stesso di caricaSuggerimenti, cambia solo il tipo di richiesta (POST e non GET)
// e il backend lo manda a un altro metodo (@PostMapping invece di @GetMapping).
// non mandiamo niente perché la stazione è già nell'indirizzo e l'utente lo dice il cookie.
// risponde con un consiglio, fatto come quelli dell'elenco.
// 429 se le richieste di oggi sono finite, 400 se la stazione non ha ancora misure
export function chiediConsiglio(id) {
  return richiesta(`/api/v1/stazioni/${id}/suggerimenti`, { method: 'POST' })
}

// GET /api/v1/stazioni/{id}/richieste-ai, risponde { rimaste, limite } per il contatore vicino al bottone (FE-6)
export function caricaRichiesteAi(id) {
  return richiesta(`/api/v1/stazioni/${id}/richieste-ai`)
}

// I campi (nel backend è CampoController).
// L'indirizzo è sempre /api/v1/campi, ma con 4 tipi di richiesta diversi che vanno a 4 metodi diversi.
// ogni campo arriva così: { idCampo, nomeCampo, numeroStazioni, perimetro }

// GET /api/v1/campi, l'array con i campi di chi è collegato
export function caricaCampi() {
  return richiesta('/api/v1/campi')
}

// POST /api/v1/campi, crea un campo (risponde 201) e restituisce il campo nuovo.
// 409 se hai già un campo con questo nome
export function creaCampo(nomeCampo) {
  return richiesta('/api/v1/campi', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    // nomeCampo deve chiamarsi come in NomeCampoDto nel backend
    body: JSON.stringify({ nomeCampo }),
  })
}

// PUT /api/v1/campi/{id}, cambia il nome e restituisce il campo aggiornato.
// mandiamo la stessa cosa della creazione perché il backend usa lo stesso NomeCampoDto. 409 se il nome è già usato
export function rinominaCampo(id, nomeCampo) {
  return richiesta(`/api/v1/campi/${id}`, {
    method: 'PUT',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ nomeCampo }),
  })
}

// PUT /api/v1/campi/{id}/perimetro, salva il perimetro e restituisce il campo aggiornato.
// punti è tipo [{ lat, lng }, ...] nell'ordine in cui l'utente ha cliccato. 400 se sono meno di 3 o più di 100
export function salvaPerimetro(id, punti) {
  return richiesta(`/api/v1/campi/${id}/perimetro`, {
    method: 'PUT',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ punti }),
  })
}

// DELETE /api/v1/campi/{id}. Risponde 204 senza niente dentro, quindi richiesta() restituisce null.
// 409 se nel campo ci sono ancora stazioni e non si può eliminare
export function eliminaCampo(id) {
  return richiesta(`/api/v1/campi/${id}`, { method: 'DELETE' })
}
