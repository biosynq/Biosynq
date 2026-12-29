// Per scaricare lo storico in CSV (requisito FE-9).
// Il file lo crea direttamente il browser con i punti che ha già scaricato per il grafico,
// quindi non serve chiedere niente al backend.
// Un CSV è un file di testo che Excel e Fogli Google aprono come una tabella: una riga per punto,
// con i valori separati da ";"

// le colonne del file. Ogni coppia è [titolo della colonna, nome del campo nel JSON del backend (PuntoGraficoDto)].
// mettiamo tutti i valori, qualunque scheda sia aperta nel grafico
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

// scrive il numero come lo vuole Excel in italiano: virgola per i decimali, al massimo un decimale
// e niente punto delle migliaia (con useGrouping: false viene "1203" e non "1.203").
// se il sensore era guasto (null o undefined) lasciamo la casella vuota, mai 0 sennò sembra una misura vera
function numero(valore) {
  if (valore === null || valore === undefined) {
    return ''
  }
  return valore.toLocaleString('it-IT', { maximumFractionDigits: 1, useGrouping: false })
}

// la data in ora italiana. Con le 24 ore mettiamo anche l'ora ("17/12/2026, 10:00"),
// con 7 o 30 giorni solo il giorno ("17/12/2026"), perché ogni riga è la media di tutto il giorno
function data(orarioUtc, conOra) {
  const opzioni = { timeZone: 'Europe/Rome', day: '2-digit', month: '2-digit', year: 'numeric' }
  if (conOra) {
    opzioni.hour = '2-digit'
    opzioni.minute = '2-digit'
  }
  return new Date(orarioUtc).toLocaleString('it-IT', opzioni)
}

// Crea il file e lo fa scaricare.
// punti sono i punti del grafico (un oggetto per misura o per giorno), conOra è true per le 24 ore,
// nomeFile è il nome del file, tipo "Oliveto di prova - 7 giorni.csv"
export function scaricaCsv(punti, conOra, nomeFile) {
  // la prima riga sono i titoli. con .map(([titolo]) => titolo) prendiamo solo il primo elemento di ogni coppia,
  // i ... davanti "spacchettano" l'array dentro quello nuovo, e join(';') unisce tutto con il ;
  const intestazione = ['Data', ...colonne.map(([titolo]) => titolo)].join(';')

  // poi una riga per ogni punto: la data e dopo i valori nello stesso ordine dei titoli.
  // ([, campo]) salta il primo elemento della coppia e prende il secondo
  const righe = punti.map((p) =>
    [data(p.orario, conOra), ...colonne.map(([, campo]) => numero(p[campo]))].join(';')
  )

  // tutto il testo del file, con le righe separate dall'a capo che usa Excel (\r\n).
  // \uFEFF all'inizio (si chiama BOM) dice a Excel che il testo è UTF-8, sennò "°" e "µ" uscirebbero come simboli strani
  const testo = '\uFEFF' + [intestazione, ...righe].join('\r\n')

  // un Blob è un file che esiste solo nella memoria del browser.
  // URL.createObjectURL gli dà un indirizzo temporaneo (tipo blob:http://localhost:5173/...)
  const file = new Blob([testo], { type: 'text/csv;charset=utf-8' })
  const indirizzo = URL.createObjectURL(file)

  // il trucco per far partire il download: creiamo al volo un link <a download> e lo "clicchiamo" da codice.
  // con download il browser scarica il file con questo nome invece di aprirlo
  const link = document.createElement('a')
  link.href = indirizzo
  link.download = nomeFile
  link.click()

  // l'indirizzo temporaneo non serve più e lo liberiamo, sennò il file resta in memoria
  URL.revokeObjectURL(indirizzo)
}
