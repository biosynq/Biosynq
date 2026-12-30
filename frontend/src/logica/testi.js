// Testi e formati che usano più componenti (la carta della Home e la pagina della stazione).
// Li teniamo qui in un posto solo, così se cambia una parola la cambiamo una volta

// Testo da mostrare per ogni stato (il colore da solo non basta:
// chi non distingue bene i colori deve poter leggere lo stato)
export const etichette = {
  verde: 'In salute',
  giallo: 'Attenzione',
  rosso: 'Pericolo',
  sconosciuto: 'Stato non disponibile',
  offline: 'Offline',
}

// Un valore del sensore con la sua unità, oppure "n.d." (non disponibile) se il sensore
// era guasto: il backend in quel caso manda null (mai 0, che sarebbe una misura vera).
export function valore(numero, unita) {
  if (numero === null || numero === undefined) {
    return 'n.d.'
  }
  return `${numero}${unita}`
}

// il testo per una stazione offline, tipo "Nessun segnale da 5 ore"
export function testoOffline(ultimoContatto) {
  if (!ultimoContatto) {
    return 'Non si è mai collegata'
  }
  // new Date(...) legge l'orario che arriva nel JSON, che è in UTC (tipo "2026-11-25T15:00:17Z").
  // se sottrai due date ottieni i millisecondi passati, e 3.600.000 ms sono un'ora
  const ore = Math.floor((Date.now() - new Date(ultimoContatto)) / 3600000)
  // Singolare con 1: "da 1 ora", "da 1 giorno" (non "da 1 ore", "da 1 giorni")
  if (ore < 24) {
    return `Nessun segnale da ${ore} ${ore === 1 ? 'ora' : 'ore'}`
  }
  const giorni = Math.floor(ore / 24)
  return `Nessun segnale da ${giorni} ${giorni === 1 ? 'giorno' : 'giorni'}`
}

// l'orario del JSON (in UTC) scritto in ora italiana, tipo "26 nov, 10:30".
// la conversione la fa toLocaleString da solo: con 'it-IT' usa parole e formato italiani,
// con timeZone 'Europe/Rome' sposta l'ora (anche con l'ora legale), come AT TIME ZONE nel backend
export function orarioItaliano(orarioUtc) {
  return new Date(orarioUtc).toLocaleString('it-IT', {
    timeZone: 'Europe/Rome',
    day: 'numeric',
    month: 'short',
    hour: '2-digit',
    minute: '2-digit',
  })
}

// Tempo passato in forma breve, es. "adesso", "12 min fa", "3 h fa", "2 g fa".
// Serve nelle carte e nelle liste, dove l'orario preciso sarebbe troppo lungo.
export function tempoFa(orarioUtc) {
  if (!orarioUtc) {
    return 'mai'
  }
  // la differenza tra adesso e quell'orario è in millisecondi, diviso 60000 dà i minuti (floor taglia i decimali)
  const minuti = Math.floor((Date.now() - new Date(orarioUtc)) / 60000)
  if (minuti < 1) return 'adesso'
  if (minuti < 60) return `${minuti} min fa`
  const ore = Math.floor(minuti / 60)
  if (ore < 24) return `${ore} h fa`
  return `${Math.floor(ore / 24)} g fa`
}

// Le iniziali di un nome per l'avatar, es. "Mario Rossi" → "MR", "gabriele" → "GA".
export function iniziali(nome) {
  if (!nome) return '?'
  // split(/\s+/) taglia il nome dove ci sono uno o più spazi, quindi "Mario  Rossi" diventa ["Mario", "Rossi"]
  const parole = nome.trim().split(/\s+/)
  const testo = parole.length > 1 ? parole[0][0] + parole[1][0] : nome.slice(0, 2)
  return testo.toUpperCase()
}

// Lo stato di una carta come lo vede l'utente: se è offline vince il grigio.
// Dal backend arriva in maiuscolo ("GIALLO"), ma le classi CSS e le etichette sono in minuscolo.
export function statoDi(carta) {
  return carta.offline ? 'offline' : carta.stato.toLowerCase()
}

// Saluto secondo l'ora del giorno (ora italiana).
export function saluto() {
  const ora = Number(new Date().toLocaleString('it-IT', { timeZone: 'Europe/Rome', hour: 'numeric' }))
  // Prima delle 5 è ancora notte: "Buongiorno" all'1:30 suonerebbe strano
  if (ora < 5) return 'Buonasera'
  if (ora < 13) return 'Buongiorno'
  if (ora < 18) return 'Buon pomeriggio'
  return 'Buonasera'
}
