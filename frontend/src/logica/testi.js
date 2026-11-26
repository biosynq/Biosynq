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
  if (ore < 24) {
    return `Nessun segnale da ${ore} ore`
  }
  return `Nessun segnale da ${Math.floor(ore / 24)} giorni`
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
