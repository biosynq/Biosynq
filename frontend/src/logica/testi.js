// Testi e formati usati da più componenti (carta della Home e pagina della stazione).
// Stanno qui, in un posto solo, così se cambia una parola si cambia una volta.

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

// Testo per una stazione offline, es. "Nessun segnale da 5 ore".
export function testoOffline(ultimoContatto) {
  if (!ultimoContatto) {
    return 'Non si è mai collegata'
  }
  // new Date(...) legge l'orario del JSON (in UTC, es. "2026-11-25T15:00:17Z").
  // Sottraendo due date si ottengono i millisecondi passati; 3.600.000 ms = 1 ora.
  const ore = Math.floor((Date.now() - new Date(ultimoContatto)) / 3600000)
  // Singolare con 1: "da 1 ora", "da 1 giorno" (non "da 1 ore", "da 1 giorni")
  if (ore < 24) {
    return `Nessun segnale da ${ore} ${ore === 1 ? 'ora' : 'ore'}`
  }
  const giorni = Math.floor(ore / 24)
  return `Nessun segnale da ${giorni} ${giorni === 1 ? 'giorno' : 'giorni'}`
}

// Orario del JSON (in UTC) scritto in ora italiana, es. "26 nov, 10:30".
// toLocaleString fa la conversione da solo: 'it-IT' = parole e formato italiani,
// timeZone 'Europe/Rome' = sposta l'ora (anche con l'ora legale), come AT TIME ZONE nel backend.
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
  // Differenza tra adesso e quell'orario, in millisecondi; diviso 60000 = minuti interi (floor taglia i decimali)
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
  // split(/\s+/) = taglia dove ci sono uno o più spazi: "Mario  Rossi" → ["Mario", "Rossi"]
  const parole = nome.trim().split(/\s+/)
  const testo = parole.length > 1 ? parole[0][0] + parole[1][0] : nome.slice(0, 2)
  return testo.toUpperCase()
}

// Lo stato di una carta come lo vede l'utente: se è offline vince il grigio.
// Dal backend arriva in maiuscolo ("GIALLO"); classi CSS ed etichette sono in minuscolo.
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
