// Esportazione dello storico in CSV (requisito FE-9).
// Il file lo crea il BROWSER con i punti che ha già scaricato per il grafico: niente richiesta al backend.
// CSV = testo che Excel e Fogli Google aprono come tabella: una riga per punto, valori separati da ";".

// Le colonne del file: [intestazione, nome del campo nel JSON del backend (PuntoGraficoDto)].
// Tutti i valori, qualunque sia la scheda scelta nel grafico.
const colonne = [
  ['Temperatura aria (°C)', 'temperaturaAria'],
  ['Umidità aria (%)', 'umiditaAria'],
  ['Temperatura suolo (°C)', 'temperaturaSuolo'],
  ['Umidità suolo (%)', 'umiditaSuolo'],
  ['EC suolo (µS/cm)', 'ecSuolo'],
  ['pH', 'phSuolo'],
  ['Azoto indicativo (mg/kg)', 'azoto'],
  ['Fosforo indicativo (mg/kg)', 'fosforo'],
  ['Potassio indicativo (mg/kg)', 'potassio'],
  ['Pioggia (mm)', 'pioggiaMm'],
]

// Un numero come lo vuole Excel in italiano: virgola per i decimali, al massimo 1 decimale,
// niente punto delle migliaia (useGrouping: false: "1203" e non "1.203").
// null/undefined (sensore guasto) → casella vuota, mai 0.
function numero(valore) {
  if (valore === null || valore === undefined) {
    return ''
  }
  return valore.toLocaleString('it-IT', { maximumFractionDigits: 1, useGrouping: false })
}

// La data in ora italiana: con 24 ore anche l'ora ("17/12/2026, 10:00"),
// con 7/30 giorni solo il giorno ("17/12/2026": ogni riga è la media di un giorno).
function data(orarioUtc, conOra) {
  const opzioni = { timeZone: 'Europe/Rome', day: '2-digit', month: '2-digit', year: 'numeric' }
  if (conOra) {
    opzioni.hour = '2-digit'
    opzioni.minute = '2-digit'
  }
  return new Date(orarioUtc).toLocaleString('it-IT', opzioni)
}

// Crea il file e lo fa scaricare.
//   punti     = i punti del grafico (array di oggetti, uno per misura o per giorno)
//   conOra    = true per le 24 ore
//   nomeFile  = es. "Oliveto di prova - 7 giorni.csv"
export function scaricaCsv(punti, conOra, nomeFile) {
  // Prima riga: le intestazioni. .map prende solo il primo elemento di ogni coppia.
  const intestazione = ['Data', ...colonne.map(([titolo]) => titolo)].join(';')

  // Una riga per punto: la data e poi i valori nello stesso ordine delle intestazioni.
  const righe = punti.map((p) =>
    [data(p.orario, conOra), ...colonne.map(([, campo]) => numero(p[campo]))].join(';')
  )

  // Tutto il testo del file: una riga per volta, separate da "a capo" (\r\n, quello che usa Excel).
  // \uFEFF all'inizio (BOM) dice a Excel che il testo è UTF-8: senza, "°" e "µ" diventerebbero simboli strani.
  const testo = '\uFEFF' + [intestazione, ...righe].join('\r\n')

  // Blob = un "file" che esiste solo nella memoria del browser.
  // URL.createObjectURL gli dà un indirizzo temporaneo (blob:http://localhost:5173/...).
  const file = new Blob([testo], { type: 'text/csv;charset=utf-8' })
  const indirizzo = URL.createObjectURL(file)

  // Il trucco per far partire il download: un link <a download> creato al volo e "cliccato" da codice.
  // download = scarica il file con questo nome invece di aprirlo.
  const link = document.createElement('a')
  link.href = indirizzo
  link.download = nomeFile
  link.click()

  // L'indirizzo temporaneo non serve più: lo liberiamo (altrimenti il file resta in memoria).
  URL.revokeObjectURL(indirizzo)
}
